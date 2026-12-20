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
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

public final class PlayerHeadUsage {
    private final Plugin plugin;
    private final Path cache;
    private final Map<Path, PlayerHeadPlan> plans = new HashMap<>();
    private final Map<Path, List<String>> published = new HashMap<>();
    private volatile PlayerHeadFrequencies frequencies;
    private volatile PlayerHeadPlan plan = PlayerHeadPlan.EMPTY;
    private Set<String> models = Set.of();
    private SchedulerTask saveTask;
    private int limit;

    public PlayerHeadUsage(Plugin plugin) {
        this.plugin = plugin;
        this.cache = plugin.dataFolderPath().resolve("cache/bedrock/head_usage.nbt");
    }

    public void configure(int limit, int decayDays, Set<Key> models) {
        this.configure(limit, decayDays, models, Set.of());
    }

    public synchronized void configure(int limit, int decayDays, Set<Key> models, Set<Path> directories) {
        if (limit == 0) {
            this.close();
            return;
        }
        this.limit = limit;
        this.models = models.stream().map(Key::asString).collect(Collectors.toUnmodifiableSet());
        this.plans.keySet().retainAll(directories);
        this.published.keySet().retainAll(directories);
        for (Path directory : directories) {
            this.readPlan(directory);
        }
        long now = System.currentTimeMillis();
        PlayerHeadPlan merged = PlayerHeadPlan.merge(this.plans.values());
        PlayerHeadFrequencies frequencies = this.frequencies;
        if (frequencies == null) {
            frequencies = new PlayerHeadFrequencies(this.load(), now, Ticker.systemTicker());
            this.saveTask = this.plugin.scheduler().asyncRepeating(this::save, 1, 1, TimeUnit.HOURS);
        }
        frequencies.configure(limit, decayDays, now, this.models, merged);
        this.plan = merged;
        this.frequencies = frequencies;
        this.updatePublished();
    }

    public synchronized void packGenerated(Path directory) {
        if (this.plans.containsKey(directory)) {
            this.readPlan(directory);
            this.updatePlan();
        }
    }

    private PlayerHeadPlan readPlan(Path directory) {
        try {
            PlayerHeadPlan plan = PlayerHeadPlan.read(directory, this.models);
            this.plans.put(directory, plan);
            return plan;
        } catch (IOException | RuntimeException e) {
            this.plugin.logger().warn(directory, "Failed to load player head models, keeping the previous plan", e);
            return this.plans.computeIfAbsent(directory, ignored -> PlayerHeadPlan.EMPTY);
        }
    }

    private void updatePlan() {
        PlayerHeadPlan merged = PlayerHeadPlan.merge(this.plans.values());
        this.frequencies.fixed(merged);
        this.plan = merged;
    }

    private void updatePublished() {
        if (this.published.size() == 1) {
            this.frequencies.published(this.published.values().iterator().next());
            return;
        }
        Set<String> hashes = new HashSet<>();
        this.published.values().forEach(hashes::addAll);
        this.frequencies.published(hashes);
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
        Path directory = file.getParent();
        if (frequencies != null) {
            PlayerHeadPlan output = this.readPlan(directory);
            this.updatePlan();
            List<String> published = previous == null ? List.of() : previous.hashes();
            PlayerHeadFrequencies.Publication publication = frequencies.prepare(this.limit, published, System.currentTimeMillis(), output.fixed());
            this.persist(publication.data());
            selected = publication.selected();
        }
        if (!selected.equals(previous)) {
            selected.write(file);
        }
        if (frequencies != null) {
            this.published.put(directory, selected.hashes());
            this.updatePublished();
        }
    }

    public synchronized void close() {
        if (this.saveTask != null) {
            this.saveTask.cancel();
            this.saveTask = null;
            this.save();
            this.frequencies = null;
            this.plan = PlayerHeadPlan.EMPTY;
            this.plans.clear();
            this.published.clear();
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
            this.persist(this.frequencies.snapshot(System.currentTimeMillis()));
        } catch (IOException e) {
            this.plugin.logger().warn(this.cache, "Failed to save player head usage", e);
        }
    }

    private void persist(@Nullable CompoundTag data) throws IOException {
        if (data == null) {
            return;
        }
        try {
            AtomicFile.write(this.cache, output -> NBTUtils.writeCompressed(data, output));
        } catch (IOException e) {
            this.frequencies.retrySave();
            throw e;
        }
    }
}
