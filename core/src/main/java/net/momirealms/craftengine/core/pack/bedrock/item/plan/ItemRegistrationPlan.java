package net.momirealms.craftengine.core.pack.bedrock.item.plan;

import net.momirealms.craftengine.core.util.Key;

import java.util.*;

public record ItemRegistrationPlan(List<ResolvedItemBinding> explicitItems, List<ResolvedItemBinding> vanillaOverrides, Map<Key, Set<Key>> entityModels, List<String> skullSkinHashes, Set<Key> exclusiveBoneItems) {
    public ItemRegistrationPlan(List<ResolvedItemBinding> explicitItems, List<ResolvedItemBinding> vanillaOverrides, Map<Key, Set<Key>> entityModels, List<String> skullSkinHashes) {
        this(explicitItems, vanillaOverrides, entityModels, skullSkinHashes, Set.of());
    }

    public ItemRegistrationPlan {
        Map<Key, Set<Key>> models = new LinkedHashMap<>();
        entityModels.forEach((item, owners) -> {
            Set<Key> sorted = new TreeSet<>(Comparator.comparing(Key::asString));
            sorted.addAll(owners);
            models.put(item, Collections.unmodifiableSet(sorted));
        });
        entityModels = Map.copyOf(models);
        explicitItems = List.copyOf(explicitItems);
        vanillaOverrides = List.copyOf(vanillaOverrides);
        skullSkinHashes = List.copyOf(skullSkinHashes);
        exclusiveBoneItems = Set.copyOf(exclusiveBoneItems);
    }

    public int size() {
        return this.explicitItems.size() + this.vanillaOverrides.size();
    }
}
