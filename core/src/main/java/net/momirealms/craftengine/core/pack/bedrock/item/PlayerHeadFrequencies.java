package net.momirealms.craftengine.core.pack.bedrock.item;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;
import com.google.common.collect.Ordering;
import it.unimi.dsi.fastutil.objects.Object2LongLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import it.unimi.dsi.fastutil.objects.ObjectLinkedOpenHashSet;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import net.momirealms.craftengine.bedrock.PlayerHeadList;
import net.momirealms.sparrow.nbt.CompoundTag;
import net.momirealms.sparrow.nbt.ListTag;
import net.momirealms.sparrow.nbt.LongTag;
import net.momirealms.sparrow.nbt.StringTag;
import net.momirealms.sparrow.nbt.Tag;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.TimeUnit;

final class PlayerHeadFrequencies {
    private static final int FORMAT_VERSION = 1;
    private final Cache<Visit, Boolean> visits;
    private final Object2LongLinkedOpenHashMap<String> counts = new Object2LongLinkedOpenHashMap<>();
    private final PlayerHeadAliases aliases;
    private final ObjectOpenHashSet<String> ordinary = new ObjectOpenHashSet<>();
    private final Object2ObjectOpenHashMap<String, Set<String>> models = new Object2ObjectOpenHashMap<>();
    private Set<String> allowedModels = Set.of();
    private final ObjectLinkedOpenHashSet<String> singletons = new ObjectLinkedOpenHashSet<>();
    private Set<String> fixed = Set.of();
    private Set<String> published = Set.of();
    private long decayInterval;
    private long lastDecay;
    private long capacity;
    private boolean dirty;

    PlayerHeadFrequencies(CompoundTag data, long now, Ticker ticker) {
        this.visits = Caffeine.newBuilder().ticker(ticker).expireAfterWrite(60, TimeUnit.SECONDS).maximumSize(65536).build();
        if (data.getInt("format_version", 0) != FORMAT_VERSION) {
            this.aliases = new PlayerHeadAliases(null);
            this.lastDecay = now;
            this.dirty = !data.isEmpty();
            return;
        }
        this.lastDecay = data.getLong("last_decay", now);
        CompoundTag saved = data.getCompound("counts");
        if (saved != null) {
            for (Map.Entry<String, Tag> entry : saved.entrySet()) {
                if (entry.getValue() instanceof LongTag count && count.getAsLong() > 0 && PlayerHeadList.isValidHash(entry.getKey())) {
                    this.counts.put(entry.getKey(), count.getAsLong());
                }
            }
        }
        this.aliases = new PlayerHeadAliases(data.getCompound("aliases"));
        ListTag savedOrdinary = data.getList("ordinary");
        if (savedOrdinary != null) {
            for (Tag tag : savedOrdinary) {
                if (tag instanceof StringTag hash && this.counts.containsKey(hash.getAsString())) {
                    this.ordinary.add(hash.getAsString());
                }
            }
        }
        CompoundTag savedModels = data.getCompound("models");
        if (savedModels != null) {
            for (Map.Entry<String, Tag> entry : savedModels.entrySet()) {
                if (entry.getValue() instanceof ListTag list && PlayerHeadList.isValidHash(entry.getKey())) {
                    Set<String> ids = new HashSet<>();
                    for (Tag tag : list) {
                        if (tag instanceof StringTag id) {
                            ids.add(id.getAsString());
                        }
                    }
                    this.models.put(entry.getKey(), Set.copyOf(ids));
                }
            }
        }
    }

    synchronized void configure(int limit, int decayDays, long now, Set<String> allowedModels) {
        this.allowedModels = allowedModels;
        this.models.replaceAll((hash, ids) -> {
            if (allowedModels.containsAll(ids)) {
                return ids;
            }
            Set<String> kept = new HashSet<>(ids);
            kept.retainAll(allowedModels);
            this.dirty = true;
            return Set.copyOf(kept);
        });
        this.models.values().removeIf(Set::isEmpty);
        this.capacity = 4L * limit;
        this.decayInterval = TimeUnit.DAYS.toMillis(decayDays);
        this.decay(now);
        if (this.counts.size() > this.capacity) {
            String[] keys = this.counts.keySet().toArray(String[]::new);
            Arrays.sort(keys, Comparator.<String>comparingLong(this.counts::getLong).thenComparing(this.published::contains));
            for (int i = 0; i < keys.length - this.capacity; i++) {
                this.counts.removeLong(keys[i]);
                this.removeHash(keys[i]);
            }
            this.dirty = true;
        }
        this.dirty |= this.aliases.trim(this.capacity);
        this.rebuildSingletons();
    }

    void record(UUID viewer, String hash) {
        this.record(viewer, hash, null, null, null);
    }

    void record(UUID viewer, String hash, @Nullable UUID id, @Nullable String name, @Nullable String model) {
        Visit visit = new Visit(viewer, hash);
        Object owner = id != null ? id : name;
        boolean seen = this.visits.getIfPresent(visit) != null;
        if (seen && owner == null && model == null) {
            return;
        }
        synchronized (this) {
            boolean first = !seen && this.visits.asMap().putIfAbsent(visit, Boolean.TRUE) == null;
            if (first) {
                this.increment(hash);
            }
            // 去重窗口可能比候选皮肤的存活时间长，不能让已淘汰的皮肤重新占用名额。
            if (!first && !this.counts.containsKey(hash) && !this.fixed.contains(hash)) {
                if (owner != null) {
                    this.dirty |= this.aliases.forget(owner);
                }
                return;
            }
            if (owner != null && this.aliases.put(owner, hash)) {
                this.aliases.trim(this.capacity);
                this.dirty = true;
            }
            if (PlayerHeadPlan.ORDINARY.equals(model)) {
                if (!this.fixed.contains(hash)) {
                    this.dirty |= this.ordinary.add(hash);
                }
            } else if (model != null && this.allowedModels.contains(model)) {
                this.recordModel(hash, model);
            }
        }
    }

    private void recordModel(String hash, String model) {
        Set<String> ids = this.models.get(hash);
        if (ids == null) {
            this.models.put(hash, Set.of(model));
        } else if (!ids.contains(model)) {
            Set<String> updated = new HashSet<>(ids);
            updated.add(model);
            this.models.put(hash, Set.copyOf(updated));
        } else {
            return;
        }
        this.dirty = true;
    }

    private void removeHash(String hash) {
        this.aliases.removeHash(hash);
        this.models.remove(hash);
        this.ordinary.remove(hash);
    }

    private void increment(String hash) {
        if (this.fixed.contains(hash)) {
            return;
        }
        long count = this.counts.getLong(hash);
        if (count == 0) {
            if (this.counts.size() >= this.capacity) {
                String victim = this.singletons.isEmpty() ? this.leastUsed() : this.singletons.removeFirst();
                this.counts.removeLong(victim);
                this.removeHash(victim);
            }
            if (!this.published.contains(hash)) {
                this.singletons.add(hash);
            }
        } else if (count == 1) {
            this.singletons.remove(hash);
        }
        this.counts.putAndMoveToLast(hash, count + 1);
        this.dirty = true;
    }

    private void rebuildSingletons() {
        // 未发布且仅见过一次的头颅按到达顺序淘汰，连续遇到新皮肤时无需反复扫描候选池。
        this.singletons.clear();
        this.counts.object2LongEntrySet().fastForEach(entry -> {
            if (entry.getLongValue() == 1 && !this.published.contains(entry.getKey())) {
                this.singletons.add(entry.getKey());
            }
        });
    }

    private String leastUsed() {
        String victim = this.counts.firstKey();
        long minimum = this.counts.getLong(victim);
        ObjectIterator<Object2LongMap.Entry<String>> iterator = this.counts.object2LongEntrySet().fastIterator();
        while (iterator.hasNext()) {
            Object2LongMap.Entry<String> entry = iterator.next();
            long count = entry.getLongValue();
            if (count < minimum || (count == minimum && this.published.contains(victim) && !this.published.contains(entry.getKey()))) {
                minimum = count;
                victim = entry.getKey();
            }
        }
        return victim;
    }

    private void decay(long now) {
        long periods = (now - this.lastDecay) / this.decayInterval;
        if (periods <= 0) {
            return;
        }
        this.lastDecay += periods * this.decayInterval;
        int shift = (int) Math.min(periods, Long.SIZE - 1);
        ObjectIterator<Object2LongMap.Entry<String>> iterator = this.counts.object2LongEntrySet().fastIterator();
        while (iterator.hasNext()) {
            Object2LongMap.Entry<String> entry = iterator.next();
            long count = entry.getLongValue() >>> shift;
            if (count == 0) {
                this.removeHash(entry.getKey());
                iterator.remove();
            } else {
                entry.setValue(count);
            }
        }
        this.rebuildSingletons();
        this.dirty = true;
    }

    synchronized void fixed(Set<String> fixed) {
        this.dirty |= this.aliases.retain(this.counts.keySet(), fixed);
        this.dirty |= this.models.keySet().removeIf(hash -> !this.counts.containsKey(hash) && !fixed.contains(hash));
        this.fixed = fixed;
        this.singletons.removeAll(fixed);
        this.dirty |= this.ordinary.removeAll(fixed);
        this.dirty |= this.counts.keySet().removeAll(fixed);
    }

    synchronized void published(Collection<String> hashes) {
        if (this.published.size() == hashes.size() && this.published.containsAll(hashes)) {
            return;
        }
        this.published = new ObjectOpenHashSet<>(hashes);
        this.rebuildSingletons();
    }

    PlayerHeadList select(int limit, Collection<String> previous, long now) {
        return this.select(limit, previous, now, this.fixed);
    }

    PlayerHeadList select(int limit, Collection<String> previous, long now, Set<String> fixed) {
        String[] hashes;
        Object2LongLinkedOpenHashMap<String> ranking = null;
        Map<Object, String> aliases;
        Map<String, Set<String>> models;
        Set<String> ordinary;
        synchronized (this) {
            this.decay(now);
            // 其他目录可能仍需收集当前目录已固定的皮肤，只在本次排名中排除。
            Object2LongLinkedOpenHashMap<String> candidates = this.counts;
            if (fixed.size() > this.fixed.size()) {
                candidates = this.counts.clone();
                candidates.keySet().removeAll(fixed);
            }
            if (candidates.size() > limit) {
                ranking = candidates == this.counts ? this.counts.clone() : candidates;
                hashes = new String[limit];
            } else {
                hashes = candidates.keySet().toArray(String[]::new);
            }
            aliases = this.aliases.snapshot();
            models = this.models.isEmpty() ? Map.of() : this.models.clone();
            ordinary = this.ordinary.isEmpty() ? Set.of() : this.ordinary.clone();
        }
        // 排序在锁外执行，未超出上限时只需按哈希确定发布顺序。
        if (ranking != null) {
            Set<String> retained = new ObjectOpenHashSet<>(previous);
            Comparator<String> order = Comparator.<String>comparingLong(ranking::getLong).reversed()
                    .thenComparing(hash -> !retained.contains(hash))
                    .thenComparing(Comparator.naturalOrder());
            Ordering.from(order).leastOf(ranking.keySet(), limit).toArray(hashes);
        }
        Arrays.sort(hashes);
        return PlayerHeadAliases.select(hashes, fixed, aliases, models, ordinary);
    }

    @Nullable
    synchronized CompoundTag snapshot(long now) {
        this.decay(now);
        if (!this.dirty) {
            return null;
        }
        CompoundTag root = new CompoundTag();
        root.putInt("format_version", FORMAT_VERSION);
        root.putLong("last_decay", this.lastDecay);
        CompoundTag saved = new CompoundTag();
        this.counts.object2LongEntrySet().fastForEach(entry -> saved.putLong(entry.getKey(), entry.getLongValue()));
        root.put("counts", saved);
        root.put("aliases", this.aliases.save(this.counts.keySet(), this.fixed));
        if (!this.ordinary.isEmpty()) {
            ListTag savedOrdinary = new ListTag();
            for (String hash : this.ordinary) {
                savedOrdinary.add(new StringTag(hash));
            }
            root.put("ordinary", savedOrdinary);
        }
        if (!this.models.isEmpty()) {
            CompoundTag savedModels = new CompoundTag();
            this.models.forEach((hash, ids) -> {
                ListTag list = new ListTag();
                for (String id : ids) {
                    list.add(new StringTag(id));
                }
                savedModels.put(hash, list);
            });
            root.put("models", savedModels);
        }
        this.dirty = false;
        return root;
    }

    synchronized void retrySave() {
        this.dirty = true;
    }

    private record Visit(UUID viewer, String hash) {
    }
}
