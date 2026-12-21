package net.momirealms.craftengine.core.pack.bedrock.item;

import com.github.benmanes.caffeine.cache.Ticker;
import com.google.gson.stream.MalformedJsonException;
import net.momirealms.craftengine.bedrock.AtomicFile;
import net.momirealms.craftengine.bedrock.PlayerHeadList;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.Plugin;
import net.momirealms.craftengine.core.plugin.scheduler.SchedulerTask;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.NBTUtils;
import net.momirealms.sparrow.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

public final class PlayerHeadUsage {
    private final Plugin plugin;
    private final Path cache;
    private final Path indexFile;
    private volatile PlayerHeadFrequencies frequencies;
    private volatile PlayerHeadPlan plan = PlayerHeadPlan.MISSING;
    private Set<String> models = Set.of();
    private SchedulerTask saveTask;
    private int limit;

    public PlayerHeadUsage(Plugin plugin) {
        this.plugin = plugin;
        this.cache = plugin.dataFolderPath().resolve("cache/bedrock/head_usage.nbt");
        this.indexFile = this.cache.resolveSibling("head_index.nbt");
    }

    public synchronized void configure(int limit, int decayDays, Set<Key> models) {
        if (limit == 0) {
            this.close();
            return;
        }
        this.limit = limit;
        Set<String> allowed = models.stream().map(Key::asString).collect(Collectors.toUnmodifiableSet());
        PlayerHeadPlan plan = this.loadPlan(allowed);
        this.models = allowed;
        long now = System.currentTimeMillis();
        PlayerHeadFrequencies frequencies = this.frequencies;
        if (frequencies == null) {
            frequencies = new PlayerHeadFrequencies(this.load(), now, Ticker.systemTicker());
            this.saveTask = this.plugin.scheduler().asyncRepeating(this::save, 1, 1, TimeUnit.HOURS);
        }
        frequencies.configure(limit, decayDays, now, plan);
        this.plan = plan;
        this.frequencies = frequencies;
    }

    public synchronized void packGenerated(PlayerHeadIndex index) throws IOException {
        CompoundTag data = index.data();
        PlayerHeadPlan plan = this.frequencies == null ? PlayerHeadPlan.MISSING : PlayerHeadPlan.read(data, this.models);
        AtomicFile.write(this.indexFile, output -> NBTUtils.writeCompressed(data, output));
        if (this.frequencies != null) {
            this.frequencies.applyPlan(plan);
            this.plan = plan;
        }
    }

    private PlayerHeadPlan loadPlan(Set<String> allowed) {
        try (InputStream input = Files.newInputStream(this.indexFile)) {
            return PlayerHeadPlan.read(NBTUtils.readCompressed(input), allowed);
        } catch (NoSuchFileException missing) {
            return PlayerHeadPlan.MISSING;
        } catch (IOException | RuntimeException e) {
            this.plugin.logger().warn(this.indexFile, "Failed to load player head index", e);
            return this.models.equals(allowed) ? this.plan : PlayerHeadPlan.MISSING;
        }
    }

    @Nullable
    public String model(Item item) {
        return this.plan.model(item);
    }

    public void record(UUID viewer, String hash) {
        this.record(viewer, hash, null, null, null);
    }

    public void record(UUID viewer, String hash, @Nullable UUID id, @Nullable String name) {
        this.record(viewer, hash, id, name, null);
    }

    public void record(UUID viewer, String hash, @Nullable UUID id, @Nullable String name, @Nullable String model) {
        PlayerHeadFrequencies frequencies = this.frequencies;
        if (frequencies != null) {
            frequencies.record(viewer, hash, id, name, model);
        }
    }

    public void recordResolved(Set<UUID> viewers, String hash, @Nullable UUID id, @Nullable String name, Set<String> models) {
        PlayerHeadFrequencies frequencies = this.frequencies;
        if (frequencies != null) {
            frequencies.recordResolved(viewers, hash, id, name, models);
        }
    }

    public synchronized void publish(Path file) throws IOException {
        PlayerHeadFrequencies frequencies = this.frequencies;
        // 没有生成过索引时，不能把已有名单当成空模型集重新发布。
        if (frequencies == null ? !Files.isRegularFile(this.indexFile) : this.plan == PlayerHeadPlan.MISSING) {
            return;
        }
        PlayerHeadList previous;
        try {
            previous = PlayerHeadList.read(file);
        } catch (NoSuchFileException missing) {
            if (frequencies == null) {
                return;
            }
            previous = null;
        } catch (MalformedJsonException invalid) {
            // 上次发布的名单只用于同频排序和跳过重复写入，无法解析时直接从采集记录重建。
            previous = null;
        }
        PlayerHeadList selected = PlayerHeadList.EMPTY;
        if (frequencies != null) {
            List<String> published = previous == null ? List.of() : previous.hashes();
            PlayerHeadFrequencies.Snapshot snapshot = frequencies.snapshot(System.currentTimeMillis());
            this.persist(snapshot);
            selected = PlayerHeadPublisher.select(snapshot, this.plan, this.limit, published);
        }
        if (!selected.equals(previous)) {
            selected.write(file);
        }
        if (frequencies != null) {
            frequencies.published(selected.hashes());
        }
    }

    public synchronized void close() {
        if (this.saveTask != null) {
            this.saveTask.cancel();
            this.saveTask = null;
            this.save();
            this.frequencies = null;
            this.plan = PlayerHeadPlan.MISSING;
            this.models = Set.of();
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
        try {
            this.persist(this.frequencies.changes(System.currentTimeMillis()));
        } catch (IOException e) {
            this.plugin.logger().warn(this.cache, "Failed to save player head usage", e);
        }
    }

    private void persist(@Nullable PlayerHeadFrequencies.Snapshot snapshot) throws IOException {
        if (snapshot == null || !snapshot.dirty()) {
            return;
        }
        try {
            AtomicFile.write(this.cache, output -> NBTUtils.writeCompressed(snapshot.data(), output));
        } catch (IOException e) {
            this.frequencies.retrySave();
            throw e;
        }
    }
}
