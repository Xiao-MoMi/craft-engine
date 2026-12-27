package net.momirealms.craftengine.core.world.chunk.storage;

import ca.spottedleaf.concurrentutil.map.concurrent.longs.ConcurrentChainedLong2ReferenceHashTable;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.world.ChunkPos;
import net.momirealms.craftengine.core.world.WorldSettings;
import net.momirealms.craftengine.core.world.chunk.CEChunk;
import net.momirealms.craftengine.core.world.chunk.Chunk;
import net.momirealms.craftengine.core.world.chunk.serialization.DefaultChunkSerializer;
import net.momirealms.sparrow.nbt.CompoundTag;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

public final class AsyncStorage implements WorldDataStorage {
    private static final int MAX_PENDING_WRITES = 256;
    private static final ExecutorService WRITE_EXECUTOR;

    static {
        AtomicInteger threadCounter = new AtomicInteger();
        ThreadFactory threadFactory = runnable -> {
            Thread thread = new Thread(runnable, "craft-engine-chunk-io-" + threadCounter.getAndIncrement());
            thread.setDaemon(true);
            return thread;
        };
        WRITE_EXECUTOR = Executors.newFixedThreadPool(Math.max(2, Runtime.getRuntime().availableProcessors() / 8), threadFactory);
    }

    private final RegionStorage storage;
    private final CompressionMethod compression;
    private final ConcurrentChainedLong2ReferenceHashTable<PendingWrite> pendingWrites = ConcurrentChainedLong2ReferenceHashTable.createWithCapacity(64);
    private final Object flushLock = new Object();
    private final AtomicLong writeFailures = new AtomicLong();

    public AsyncStorage(RegionStorage storage) {
        this(storage, CompressionMethod.fromId(Config.compressionMethod()));
    }

    AsyncStorage(RegionStorage storage, CompressionMethod compression) {
        this.storage = storage;
        this.compression = compression;
    }

    RegionStorage delegate() {
        return this.storage;
    }

    long writeFailures() {
        return this.writeFailures.get();
    }

    @Override
    public StorageType storageType() {
        return this.storage.storageType();
    }

    void writeForMaintenance(ChunkPos pos, CompoundTag tag) throws IOException {
        // 在迁移工作线程直接执行写入，仍与常规异步保存共用同一坐标的写入槽。
        PendingWrite pending = new PendingWrite(null, tag);
        if (this.pendingWrites.putIfAbsent(pos.longKey, pending) != null) {
            throw new IOException("Chunk already has a pending save at " + pos);
        }
        boolean current;
        try {
            this.storage.writeChunkTagAt(pos, tag);
        } finally {
            current = this.finishWrite(pos, pending);
        }
        if (!current) {
            throw new IOException("Chunk was modified during migration at " + pos);
        }
    }

    @Override
    public WorldSettings readSettings() throws IOException {
        return this.storage.readSettings();
    }

    @Override
    public void writeSettings(WorldSettings settings) throws IOException {
        this.storage.writeSettings(settings);
    }

    @Override
    @NotNull
    public CEChunk readChunkAt(@NotNull CEWorld world, @NotNull ChunkPos pos, @Nullable Chunk chunkAccess) throws IOException {
        PendingWrite pending = this.pendingWrites.get(pos.longKey);
        if (pending == null) {
            return this.storage.readChunkAt(world, pos, chunkAccess);
        }
        CompoundTag tag = pending.tag();
        if (tag == null) {
            return this.storage.chunkFactory().create(world, pos);
        }
        return DefaultChunkSerializer.deserialize(this.storage.chunkFactory(), world, pos, tag);
    }

    @Override
    @Nullable
    public CompoundTag readChunkTagAt(@NotNull ChunkPos pos) throws IOException {
        PendingWrite pending = this.pendingWrites.get(pos.longKey);
        if (pending == null) {
            return this.storage.readChunkTagAt(pos);
        }
        CompoundTag tag = pending.tag();
        return tag == null ? null : tag.copy();
    }

    @Override
    public void writeChunkAt(@NotNull ChunkPos pos, @NotNull CEChunk chunk) {
        this.submit(pos, new PendingWrite(chunk, DefaultChunkSerializer.serialize(chunk)));
        this.awaitWriteCapacity();
    }

    @Override
    public void writeChunkSnapshot(@NotNull CEChunk chunk) {
        this.submit(chunk.chunkPos(), new PendingWrite(chunk));
    }

    @Override
    public void writeChunkTagAt(@NotNull ChunkPos pos, @Nullable CompoundTag nbt) {
        this.submit(pos, new PendingWrite(null, nbt));
        this.awaitWriteCapacity();
    }

    @Override
    public void clearChunkAt(@NotNull ChunkPos pos) {
        this.writeChunkTagAt(pos, null);
    }

    private void submit(ChunkPos pos, PendingWrite write) {
        // 同一坐标只启动一个写入任务，后续提交直接替换尚未写出的快照。
        if (this.pendingWrites.put(pos.longKey, write) == null) {
            WRITE_EXECUTOR.execute(() -> this.runWrite(pos));
        }
    }

    private void runWrite(ChunkPos pos) {
        PendingWrite pending = this.pendingWrites.get(pos.longKey);
        try {
            CompoundTag tag = pending.tag();
            if (tag == null) {
                this.storage.clearChunkAt(pos);
            } else {
                byte[] data = RegionFile.encodeChunkData(this.compression, tag);
                this.storage.writeChunkDataAt(pos, data);
            }
        } catch (Throwable t) {
            this.writeFailures.incrementAndGet();
            if (pending.chunk != null) {
                pending.chunk.setUnsaved(true);
            }
            CraftEngine.instance().logger().warn("Failed to save chunk at " + pos, t);
        } finally {
            this.finishWrite(pos, pending);
        }
    }

    private boolean finishWrite(ChunkPos pos, PendingWrite pending) {
        // 只有写出的仍是最新版本时才能移除，否则继续保存新版本。
        if (this.pendingWrites.remove(pos.longKey, pending) != pending) {
            WRITE_EXECUTOR.execute(() -> this.runWrite(pos));
            return false;
        }
        synchronized (this.flushLock) {
            this.flushLock.notifyAll();
        }
        return true;
    }

    @Override
    public void awaitWriteCapacity() {
        if (this.pendingWrites.size() < MAX_PENDING_WRITES) {
            return;
        }
        long start = System.currentTimeMillis();
        boolean warned = false;
        synchronized (this.flushLock) {
            while (this.pendingWrites.size() >= MAX_PENDING_WRITES) {
                try {
                    this.flushLock.wait(10_000L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                if (!warned && System.currentTimeMillis() - start >= 10_000L && this.pendingWrites.size() >= MAX_PENDING_WRITES) {
                    warned = true;
                    CraftEngine.instance().logger().warn("Chunk IO executor is falling behind, pending writes: " + this.pendingWrites.size());
                }
            }
        }
    }

    private void awaitPendingWrites() {
        boolean interrupted = false;
        synchronized (this.flushLock) {
            while (!this.pendingWrites.isEmpty()) {
                try {
                    this.flushLock.wait();
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void flush() throws IOException {
        this.awaitPendingWrites();
        this.storage.flush();
    }

    @Override
    public void close() throws IOException {
        this.awaitPendingWrites();
        this.storage.close();
    }

    private static final class PendingWrite {
        @Nullable
        private final CEChunk chunk;
        @Nullable
        private CompoundTag tag;
        @Nullable
        private Supplier<@Nullable CompoundTag> snapshot;

        private PendingWrite(@Nullable CEChunk chunk, @Nullable CompoundTag tag) {
            this.chunk = chunk;
            this.tag = tag;
        }

        private PendingWrite(CEChunk chunk) {
            this.chunk = chunk;
            this.snapshot = DefaultChunkSerializer.snapshot(chunk);
        }

        @Nullable
        private synchronized CompoundTag tag() {
            // 保存完成前发生读取时，与写入线程共用同一份序列化结果。
            if (this.snapshot != null) {
                this.tag = this.snapshot.get();
                this.snapshot = null;
            }
            return this.tag;
        }
    }
}
