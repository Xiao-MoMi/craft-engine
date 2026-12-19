package net.momirealms.craftengine.core.pack.bedrock.item;

import com.github.benmanes.caffeine.cache.Ticker;
import com.google.gson.stream.JsonReader;
import net.momirealms.craftengine.bedrock.*;
import net.momirealms.craftengine.core.plugin.Plugin;
import net.momirealms.craftengine.core.plugin.scheduler.SchedulerTask;
import net.momirealms.craftengine.core.util.NBTUtils;
import net.momirealms.sparrow.nbt.CompoundTag;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class PlayerHeadUsage {
    private final Plugin plugin;
    private final Path cache;
    private volatile PlayerHeadFrequencies frequencies;
    private SchedulerTask saveTask;
    private int limit;

    public PlayerHeadUsage(Plugin plugin) {
        this.plugin = plugin;
        this.cache = plugin.dataFolderPath().resolve("cache/bedrock/head_usage.nbt");
    }

    public synchronized void configure(int limit, int decayDays) {
        if (limit == 0) {
            this.close();
            return;
        }
        this.limit = limit;
        long now = System.currentTimeMillis();
        if (this.frequencies == null) {
            PlayerHeadFrequencies loaded = new PlayerHeadFrequencies(this.load(), now, Ticker.systemTicker());
            loaded.configure(limit, decayDays, now);
            this.frequencies = loaded;
            this.saveTask = this.plugin.scheduler().asyncRepeating(this::save, 1, 1, TimeUnit.HOURS);
        } else {
            this.frequencies.configure(limit, decayDays, now);
        }
    }

    public void record(UUID viewer, String hash) {
        PlayerHeadFrequencies frequencies = this.frequencies;
        if (frequencies != null) {
            frequencies.record(viewer, hash);
        }
    }

    public synchronized void publish(Path file) throws IOException {
        if (this.frequencies == null) {
            if (Files.isRegularFile(this.cache) && !PlayerHeadList.read(file).isEmpty()) {
                PlayerHeadList.write(file, List.of());
            }
            return;
        }
        this.frequencies.fixed(fixedHashes(file.getParent()));
        List<String> previous = PlayerHeadList.read(file);
        List<String> selected = this.frequencies.select(this.limit, Set.copyOf(previous), System.currentTimeMillis());
        if (!selected.equals(previous) || Files.notExists(file)) {
            PlayerHeadList.write(file, selected);
        }
        this.frequencies.published(Set.copyOf(selected));
    }

    public synchronized void close() {
        if (this.saveTask != null) {
            this.saveTask.cancel();
            this.saveTask = null;
            this.save();
            this.frequencies = null;
        }
    }

    private CompoundTag load() {
        if (Files.exists(this.cache)) {
            try (InputStream input = Files.newInputStream(this.cache)) {
                return NBTUtils.readCompressed(input);
            } catch (IOException e) {
                this.plugin.logger().warn(this.cache, "Failed to load player head usage", e);
            }
        }
        return new CompoundTag();
    }

    private synchronized void save() {
        if (this.frequencies == null) {
            return;
        }
        CompoundTag data = this.frequencies.snapshot(System.currentTimeMillis());
        if (data != null) {
            try {
                AtomicFile.write(this.cache, output -> NBTUtils.writeCompressed(data, output));
            } catch (IOException e) {
                this.frequencies.retrySave();
                this.plugin.logger().warn(this.cache, "Failed to save player head usage", e);
            }
        }
    }

    private static Set<String> fixedHashes(Path directory) throws IOException {
        if (Files.notExists(directory)) {
            return Set.of();
        }
        Set<String> hashes = new HashSet<>();
        try (DirectoryStream<Path> bundles = Files.newDirectoryStream(directory, "*" + BedrockPackFiles.DATA_EXTENSION)) {
            for (Path bundle : bundles) {
                readFixedHashes(bundle, hashes);
            }
        }
        return hashes;
    }

    private static void readFixedHashes(Path bundle, Set<String> hashes) throws IOException {
        try (ZipFile zip = new ZipFile(bundle.toFile())) {
            ZipEntry items = zip.getEntry(RegistrationPlanKind.ITEM.file());
            if (items == null) {
                return;
            }
            // 固定皮肤位于注册计划头部，不解析后面的物品变体。
            try (JsonReader reader = new JsonReader(new InputStreamReader(zip.getInputStream(items), StandardCharsets.UTF_8))) {
                reader.beginObject();
                while (reader.hasNext()) {
                    String field = reader.nextName();
                    if (BedrockPackLayout.ENTRIES.equals(field)) {
                        return;
                    }
                    if (BedrockPackLayout.SKULL_SKIN_HASHES.equals(field)) {
                        reader.beginArray();
                        while (reader.hasNext()) {
                            hashes.add(reader.nextString());
                        }
                        return;
                    }
                    reader.skipValue();
                }
            }
        }
    }
}
