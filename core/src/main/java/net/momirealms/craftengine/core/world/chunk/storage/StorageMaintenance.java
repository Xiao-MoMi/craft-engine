package net.momirealms.craftengine.core.world.chunk.storage;

import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.world.ChunkPos;
import net.momirealms.sparrow.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;

public final class StorageMaintenance implements AutoCloseable {
    private static final AtomicReference<StorageMaintenance> CURRENT = new AtomicReference<>();
    private static final int REGION_SIZE = 32;
    private final AtomicLong submitted = new AtomicLong();
    private final AtomicLong completed = new AtomicLong();
    private final AtomicLong failed = new AtomicLong();
    private final AtomicLong checked = new AtomicLong();
    private long total;
    private boolean migration;
    private boolean finished;

    private StorageMaintenance() {
    }

    public static StorageMaintenance acquire() {
        StorageMaintenance maintenance = new StorageMaintenance();
        if (!CURRENT.compareAndSet(null, maintenance)) {
            throw new IllegalStateException("Another storage cleanup or migration is in progress.");
        }
        return maintenance;
    }

    @Override
    public void close() {
        CURRENT.compareAndSet(this, null);
    }

    public static WorldDataStorage validate(WorldDataStorage live, Path directory, StorageType configured, StorageType requested) {
        while (live instanceof CachedStorage<?> || live instanceof LifecycleCachedStorage) {
            live = live instanceof CachedStorage<?> cache ? cache.delegate() : ((LifecycleCachedStorage) live).delegate();
        }
        StorageType active = live.storageType();
        if (active == null || active == StorageType.NONE || requested == StorageType.NONE) {
            throw new IllegalStateException("A persistent MCA, LINEAR or PDC storage backend is required.");
        }
        if (active != configured) {
            throw new IllegalStateException("Active storage " + active + " differs from configured " + configured + ". Restart the server first.");
        }
        if (active == requested) {
            throw new IllegalStateException("Cannot use the active storage type as the alternate backend: " + active);
        }
        if (!active.requiresWorldChunk()) {
            WorldDataStorage backend = live instanceof AsyncStorage async ? async.delegate() : live;
            Path expected = directory.resolve(CEWorld.REGION_DIRECTORY).toAbsolutePath().normalize();
            if (!(backend instanceof RegionStorage region) || !region.folder().toAbsolutePath().normalize().equals(expected)) {
                throw new IllegalStateException("Cannot verify the active storage directory.");
            }
        }
        return live;
    }

    public static List<ChunkPos> regions(Path directory, StorageType type) throws IOException {
        Path folder = directory.resolve(type.requiresWorldChunk() ? "region" : CEWorld.REGION_DIRECTORY);
        List<ChunkPos> regions = new ArrayList<>();
        scan(folder, type, false, (path, pos) -> regions.add(pos));
        if (regions.isEmpty()) {
            throw new IOException("No " + type + " region files found in " + folder);
        }
        regions.sort(Comparator.comparingInt(ChunkPos::x).thenComparingInt(ChunkPos::z));
        return regions;
    }

    public static void checkDirectory(Path folder, boolean allowMissing) throws IOException {
        BasicFileAttributes attributes;
        try {
            attributes = Files.readAttributes(folder, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        } catch (NoSuchFileException missing) {
            if (allowMissing) {
                return;
            }
            throw missing;
        }
        if (!attributes.isDirectory() || attributes.isSymbolicLink() || attributes.isOther()) {
            throw new IOException("Not a regular storage directory: " + folder);
        }
    }

    private static boolean regularFile(Path file) throws IOException {
        BasicFileAttributes attributes = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        return attributes.isRegularFile() && !attributes.isSymbolicLink() && !attributes.isOther();
    }

    private static void scan(Path folder, StorageType type, boolean includeExternal, BiConsumer<Path, ChunkPos> visitor) throws IOException {
        checkDirectory(folder, false);
        String prefix = type == StorageType.LINEAR ? LinearRegionFileStorage.REGION_FILE_PREFIX : MCARegionFileStorage.REGION_FILE_PREFIX;
        String suffix = type == StorageType.LINEAR ? LinearRegionFileStorage.REGION_FILE_SUFFIX : MCARegionFileStorage.REGION_FILE_SUFFIX;
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(folder)) {
            for (Path file : entries) {
                ChunkPos pos = RegionStorage.parseRegionFileCoordinates(file, prefix, suffix);
                if (pos == null && includeExternal && type == StorageType.MCA) {
                    pos = RegionStorage.parseCoordinates(file, RegionFile.EXTERNAL_FILE_PREFIX, RegionFile.EXTERNAL_FILE_SUFFIX);
                }
                if (pos != null && regularFile(file)) {
                    visitor.accept(file, pos);
                }
            }
        }
    }

    public void clearFiles(Path directory, StorageType type, Runnable check, BiConsumer<Path, IOException> onFailure) throws IOException, InterruptedException {
        if (type != StorageType.MCA && type != StorageType.LINEAR) {
            throw new IllegalArgumentException("Only region storage files can be deleted.");
        }
        Path folder = directory.resolve(CEWorld.REGION_DIRECTORY);
        List<Path> files = new ArrayList<>();
        scan(folder, type, true, (file, pos) -> files.add(file));
        this.total = files.size();
        for (Path file : files) {
            checkInterrupted();
            check.run();
            checkDirectory(folder, false);
            try {
                if (regularFile(file) && Files.deleteIfExists(file)) {
                    this.completed.incrementAndGet();
                }
            } catch (NoSuchFileException missing) {
                checkDirectory(folder, false);
            } catch (IOException error) {
                this.failed.incrementAndGet();
                onFailure.accept(file, error);
            }
            this.checked.incrementAndGet();
        }
        this.finished = true;
    }

    public void process(List<ChunkPos> regions, ChunkOperation operation, Runnable check, BiConsumer<ChunkPos, Throwable> onFailure) throws InterruptedException {
        this.total = (long) regions.size() * REGION_SIZE * REGION_SIZE;
        int threads = Math.clamp(Runtime.getRuntime().availableProcessors() / 2, 2, 16);
        try (ExecutorService workers = Executors.newFixedThreadPool(threads, Thread.ofPlatform().name("craftengine-storage-worker-", 0).daemon().factory())) {
            List<CompletableFuture<Void>> batch = new ArrayList<>(REGION_SIZE);
            for (ChunkPos region : regions) {
                for (int x = 0; x < REGION_SIZE; x++) {
                    checkInterrupted();
                    check.run();
                    try {
                        for (int z = 0; z < REGION_SIZE; z++) {
                            ChunkPos pos = new ChunkPos(region.x + x, region.z + z);
                            batch.add(CompletableFuture.runAsync(() -> this.processOne(pos, operation, onFailure), workers));
                        }
                    } finally {
                        // 提交中断或被拒绝时也必须等已启动的任务全部结束，才能关闭本次打开的存储。
                        CompletableFuture.allOf(batch.toArray(CompletableFuture[]::new)).join();
                        batch.clear();
                    }
                }
            }
            checkInterrupted();
        }
        this.finished = !this.migration;
    }

    private void processOne(ChunkPos pos, ChunkOperation operation, BiConsumer<ChunkPos, Throwable> onFailure) {
        try {
            if (operation.apply(pos)) {
                this.completed.incrementAndGet();
            }
        } catch (Exception error) {
            this.failed.incrementAndGet();
            onFailure.accept(pos, error);
        } finally {
            this.checked.incrementAndGet();
        }
    }

    private static void checkInterrupted() throws InterruptedException {
        if (Thread.interrupted()) {
            throw new InterruptedException("Storage maintenance interrupted");
        }
    }

    public void migrate(WorldDataStorage active, WorldDataStorage alternate, boolean fromAlternate, ChunkData chunks, ChunkProcessor processor) throws IOException, InterruptedException {
        this.migration = true;
        try (alternate) {
            WorldDataStorage source = fromAlternate ? alternate : active;
            WorldDataStorage target = fromAlternate ? active : alternate;
            long failures = active instanceof AsyncStorage async ? async.writeFailures() : 0;
            active.flush();
            processor.process(source.storageType(), pos -> this.copy(pos, source, target, chunks));
            target.flush();
            if (active instanceof AsyncStorage async && async.writeFailures() != failures) {
                throw new IOException("An asynchronous world save failed during migration.");
            }
        }
        this.finished = true;
    }

    private boolean copy(ChunkPos pos, WorldDataStorage source, WorldDataStorage target, ChunkData chunks) throws IOException {
        CompoundTag tag = source.storageType().requiresWorldChunk() ? chunks.read(pos) : source.readChunkTagAt(pos);
        if (tag == null) {
            return false;
        }
        this.submitted.incrementAndGet();
        if (target.storageType().requiresWorldChunk()) {
            chunks.write(pos, tag);
        } else if (target instanceof AsyncStorage async) {
            async.writeForMaintenance(pos, tag);
        } else {
            target.writeChunkTagAt(pos, tag);
        }
        return true;
    }

    @Nullable
    public <C, T> T withChunk(Executor owner, Supplier<CompletableFuture<C>> load, Function<C, T> action, Runnable check) {
        AtomicBoolean claimed = new AtomicBoolean();
        // 加载回调可能在其他线程完成，获取与访问都需要调度到区块归属线程。
        CompletableFuture<T> result = CompletableFuture.supplyAsync(() -> {
            if (claimed.get() || CURRENT.get() != this) {
                throw new IllegalStateException("Chunk request cancelled");
            }
            check.run();
            return load.get();
        }, owner).thenCompose(future -> future).thenApplyAsync(loaded -> {
            if (!claimed.compareAndSet(false, true)) {
                throw new IllegalStateException("Chunk operation cancelled");
            }
            check.run();
            return action.apply(loaded);
        }, owner);
        return awaitChunk(result, claimed, check);
    }

    @Nullable
    private static <T> T awaitChunk(CompletableFuture<T> result, AtomicBoolean claimed, Runnable check) {
        while (!result.isDone()) {
            try {
                return result.get(1, TimeUnit.SECONDS);
            } catch (TimeoutException ignored) {
                // 插件停用时平台可能直接丢弃调度队列。只取消尚未开始的回调，已开始的必须等它结束。
                try {
                    check.run();
                } catch (RuntimeException unavailable) {
                    if (claimed.compareAndSet(false, true)) {
                        result.cancel(false);
                        throw unavailable;
                    }
                    break;
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                if (claimed.compareAndSet(false, true)) {
                    result.cancel(false);
                    throw new CompletionException(interrupted);
                }
                break;
            } catch (ExecutionException error) {
                throw new CompletionException(error.getCause());
            }
        }
        return result.join();
    }

    public boolean successful() {
        return this.finished && this.checked.get() == this.total && this.failed.get() == 0 && (!this.migration || this.submitted.get() == this.completed.get());
    }

    public boolean hasChanges() {
        return this.completed.get() > 0;
    }

    public long checked() {
        return this.checked.get();
    }

    public String summary() {
        String changes = this.migration ? ", submitted: " + this.submitted.get() + ", migrated: " : ", deleted: ";
        return "Checked: " + this.checked.get() + "/" + this.total + changes + this.completed.get()
                + ", unchanged: " + (this.checked.get() - this.completed.get() - this.failed.get()) + ", failed: " + this.failed.get();
    }

    @FunctionalInterface
    public interface ChunkProcessor {

        void process(StorageType type, ChunkOperation operation) throws IOException, InterruptedException;
    }

    @FunctionalInterface
    public interface ChunkOperation {

        boolean apply(ChunkPos pos) throws IOException;
    }

    public interface ChunkData {

        @Nullable
        CompoundTag read(ChunkPos pos) throws IOException;

        void write(ChunkPos pos, CompoundTag tag) throws IOException;
    }
}
