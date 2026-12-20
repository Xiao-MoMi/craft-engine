package net.momirealms.craftengine.core.pack.bedrock.item;

import com.google.common.collect.Sets;
import it.unimi.dsi.fastutil.longs.LongHeapPriorityQueue;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectMaps;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import net.momirealms.craftengine.bedrock.PlayerHeadList;

import java.util.*;

final class PlayerHeadPublisher {

    private PlayerHeadPublisher() {
    }

    static PlayerHeadList select(PlayerHeadFrequencies.Snapshot usage, PlayerHeadPlan plan, int limit, List<String> previous) {
        Set<String> selected = candidates(usage, plan);
        if (selected.isEmpty() && plan.fixed().isEmpty()) {
            return PlayerHeadList.EMPTY;
        }
        Set<String> ordinary = usage.ordinary();
        if (selected.size() > limit) {
            selected = rank(selected, usage.counts(), limit, previous);
            ordinary = Sets.intersection(selected, ordinary);
        }
        return assemble(selected, ordinary, usage, plan);
    }

    private static Set<String> rank(Set<String> candidates, Object2LongMap<String> counts, int limit, List<String> previous) {
        // 按频次取前 limit 项，仅在最后一个名额发生同频竞争时比较上一轮名单和哈希。
        LongHeapPriorityQueue frequencies = new LongHeapPriorityQueue(limit);
        for (String hash : candidates) {
            long count = counts.getLong(hash);
            if (frequencies.size() < limit) {
                frequencies.enqueue(count);
            } else if (count > frequencies.firstLong()) {
                frequencies.dequeueLong();
                frequencies.enqueue(count);
            }
        }
        long threshold = frequencies.firstLong();
        Set<String> selected = new ObjectOpenHashSet<>(limit);
        Set<String> published = new ObjectOpenHashSet<>(previous);
        List<String> retained = new ArrayList<>(previous.size());
        List<String> newcomers = new ArrayList<>(limit);
        for (String hash : candidates) {
            long count = counts.getLong(hash);
            if (count > threshold) {
                selected.add(hash);
            } else if (count == threshold) {
                List<String> tied = published.contains(hash) ? retained : newcomers;
                tied.add(hash);
            }
        }
        fill(selected, retained, limit);
        fill(selected, newcomers, limit);
        return selected;
    }

    private static void fill(Set<String> selected, List<String> tied, int limit) {
        int remaining = limit - selected.size();
        if (remaining == 0) {
            return;
        }
        if (tied.size() > remaining) {
            tied.sort(null);
        }
        for (int i = 0, count = Math.min(remaining, tied.size()); i < count; i++) {
            selected.add(tied.get(i));
        }
    }

    private static Set<String> candidates(PlayerHeadFrequencies.Snapshot usage, PlayerHeadPlan plan) {
        if (usage.models().isEmpty() || plan.headModelIds().isEmpty()) {
            return usage.ordinary();
        }
        Set<String> candidates = usage.ordinary();
        for (Object2ObjectMap.Entry<String, Set<String>> entry : Object2ObjectMaps.fastIterable(usage.models())) {
            String hash = entry.getKey();
            if (plan.fixed().contains(hash) || candidates.contains(hash) || Collections.disjoint(entry.getValue(), plan.headModelIds())) {
                continue;
            }
            if (candidates == usage.ordinary()) {
                candidates = new ObjectOpenHashSet<>(usage.ordinary().size() + usage.models().size());
                candidates.addAll(usage.ordinary());
            }
            candidates.add(hash);
        }
        return candidates;
    }

    private static PlayerHeadList assemble(Set<String> selected, Set<String> ordinary, PlayerHeadFrequencies.Snapshot usage, PlayerHeadPlan plan) {
        Set<String> fixed = plan.fixed();
        Map<String, String> names = new Object2ObjectOpenHashMap<>();
        Map<UUID, String> uuids = new Object2ObjectOpenHashMap<>();
        usage.aliases().forEach((owner, hash) -> {
            if (selected.contains(hash) || fixed.contains(hash)) {
                if (owner instanceof UUID id) {
                    uuids.put(id, hash);
                } else {
                    names.put((String) owner, hash);
                }
            }
        });
        Map<String, Set<String>> models = new Object2ObjectOpenHashMap<>(Math.min(usage.models().size(), selected.size() + fixed.size()));
        Set<String> enabled = plan.headModelIds();
        usage.models().forEach((hash, ids) -> {
            if (ids.isEmpty() || (!selected.contains(hash) && !fixed.contains(hash))) {
                return;
            }
            if (enabled.containsAll(ids)) {
                models.put(hash, ids);
            } else if (ids.size() > 1) {
                Set<String> active = Set.copyOf(Sets.intersection(ids, enabled));
                if (!active.isEmpty()) {
                    models.put(hash, active);
                }
            }
        });
        String[] hashes = selected.toArray(String[]::new);
        Arrays.sort(hashes);
        return new PlayerHeadList(Arrays.asList(hashes), names, uuids, models, ordinary);
    }
}
