package net.momirealms.craftengine.core.pack.bedrock.item.plan;

import net.momirealms.craftengine.core.util.Key;

import java.util.*;

public record ItemRegistrationPlan(List<ResolvedItemBinding> explicitItems, List<ResolvedItemBinding> vanillaOverrides, Map<Key, Set<Key>> entityModels, List<String> skullSkinHashes, Set<Key> exclusiveBoneItems) {
    public ItemRegistrationPlan(List<ResolvedItemBinding> explicitItems, List<ResolvedItemBinding> vanillaOverrides, Map<Key, Set<Key>> entityModels, List<String> skullSkinHashes) {
        this(explicitItems, vanillaOverrides, entityModels, skullSkinHashes, Set.of());
    }

    public ItemRegistrationPlan {
        Map<Key, Set<Key>> models = HashMap.newHashMap(entityModels.size());
        entityModels.forEach((item, owners) -> models.put(item, sortedOwners(owners)));
        entityModels = Map.copyOf(models);
        explicitItems = List.copyOf(explicitItems);
        vanillaOverrides = List.copyOf(vanillaOverrides);
        skullSkinHashes = List.copyOf(skullSkinHashes);
        exclusiveBoneItems = Set.copyOf(exclusiveBoneItems);
    }

    private static Set<Key> sortedOwners(Set<Key> owners) {
        if (owners.size() == 1) {
            return Set.of(owners.iterator().next());
        }
        if (owners.isEmpty()) {
            return Set.of();
        }
        Set<Key> sorted = new TreeSet<>(Comparator.comparing(Key::asString));
        sorted.addAll(owners);
        return Collections.unmodifiableSet(sorted);
    }

    public int size() {
        return this.explicitItems.size() + this.vanillaOverrides.size();
    }
}
