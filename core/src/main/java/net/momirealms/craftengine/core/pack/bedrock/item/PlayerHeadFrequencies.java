package net.momirealms.craftengine.core.pack.bedrock.item;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;
import it.unimi.dsi.fastutil.objects.Object2LongLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import it.unimi.dsi.fastutil.objects.ObjectLinkedOpenHashSet;
import net.momirealms.craftengine.bedrock.PlayerHeadList;
import net.momirealms.sparrow.nbt.CompoundTag;
import net.momirealms.sparrow.nbt.LongTag;
import net.momirealms.sparrow.nbt.Tag;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.TimeUnit;

final class PlayerHeadFrequencies {
    private final Cache<Visit, Boolean> visits;
    private final Object2LongLinkedOpenHashMap<String> counts = new Object2LongLinkedOpenHashMap<>();
    private final ObjectLinkedOpenHashSet<String> singletons = new ObjectLinkedOpenHashSet<>();
    private Set<String> fixed = Set.of();
    private Set<String> published = Set.of();
    private long decayInterval;
    private long lastDecay;
    private long capacity;
    private boolean dirty;

    PlayerHeadFrequencies(CompoundTag data, long now, Ticker ticker) {
        this.visits = Caffeine.newBuilder().ticker(ticker).expireAfterWrite(60, TimeUnit.SECONDS).maximumSize(65536).build();
        this.lastDecay = data.getLong("last_decay", now);
        CompoundTag saved = data.getCompound("counts");
        if (saved != null) {
            for (Map.Entry<String, Tag> entry : saved.entrySet()) {
                if (entry.getValue() instanceof LongTag count && count.getAsLong() > 0 && PlayerHeadList.isValidHash(entry.getKey())) {
                    this.counts.put(entry.getKey(), count.getAsLong());
                }
            }
        }
    }

    synchronized void configure(int limit, int decayDays, long now) {
        this.capacity = 4L * limit;
        this.decayInterval = TimeUnit.DAYS.toMillis(decayDays);
        this.decay(now);
        if (this.counts.size() > this.capacity) {
            String[] keys = this.counts.keySet().toArray(String[]::new);
            Arrays.sort(keys, Comparator.<String>comparingLong(this.counts::getLong).thenComparing(this.published::contains));
            for (int i = 0; i < keys.length - this.capacity; i++) {
                this.counts.removeLong(keys[i]);
            }
            this.dirty = true;
        }
        this.rebuildSingletons();
    }

    void record(UUID viewer, String hash) {
        if (this.visits.asMap().putIfAbsent(new Visit(viewer, hash), Boolean.TRUE) == null) {
            this.increment(hash);
        }
    }

    private synchronized void increment(String hash) {
        if (this.fixed.contains(hash)) {
            return;
        }
        long count = this.counts.getLong(hash);
        if (count == 0) {
            if (this.counts.size() >= this.capacity) {
                this.counts.removeLong(this.singletons.isEmpty() ? this.leastUsed() : this.singletons.removeFirst());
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
                iterator.remove();
            } else {
                entry.setValue(count);
            }
        }
        this.rebuildSingletons();
        this.dirty = true;
    }

    synchronized void fixed(Set<String> fixed) {
        this.fixed = fixed;
        this.singletons.removeAll(fixed);
        this.dirty |= this.counts.keySet().removeAll(fixed);
    }

    synchronized void published(Set<String> hashes) {
        this.published = hashes;
        this.rebuildSingletons();
    }

    List<String> select(int limit, Set<String> previous, long now) {
        Object2LongLinkedOpenHashMap<String> snapshot;
        synchronized (this) {
            this.decay(now);
            snapshot = this.counts.clone();
        }
        Comparator<String> order = Comparator.<String>comparingLong(snapshot::getLong).reversed()
                .thenComparing(hash -> !previous.contains(hash))
                .thenComparing(Comparator.naturalOrder());
        return snapshot.keySet().stream().sorted(order).limit(limit).sorted().toList();
    }

    @Nullable
    synchronized CompoundTag snapshot(long now) {
        this.decay(now);
        if (!this.dirty) {
            return null;
        }
        CompoundTag root = new CompoundTag();
        root.putLong("last_decay", this.lastDecay);
        CompoundTag saved = new CompoundTag();
        this.counts.object2LongEntrySet().fastForEach(entry -> saved.putLong(entry.getKey(), entry.getLongValue()));
        root.put("counts", saved);
        this.dirty = false;
        return root;
    }

    synchronized void retrySave() {
        this.dirty = true;
    }

    private record Visit(UUID viewer, String hash) {
    }
}
