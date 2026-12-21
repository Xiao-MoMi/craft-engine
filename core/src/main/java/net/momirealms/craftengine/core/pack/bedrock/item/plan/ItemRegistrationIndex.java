package net.momirealms.craftengine.core.pack.bedrock.item.plan;

import net.momirealms.craftengine.core.util.Key;

import java.util.*;

final class ItemRegistrationIndex {
    // 按 Java 客户端收到的物品类型和 item_model 查找该组合首次注册的基岩物品 ID，供后续绑定复用。
    private final Map<ClientModel, Key> models;
    // 记录所有已占用的基岩物品 ID，包括共用同一模型组合的不同物品 ID，用于检查注册冲突。
    private final Set<Key> identifiers;
    private final Map<Key, Map<Float, ResolvedItemBinding>> headOverrides = new HashMap<>();

    ItemRegistrationIndex(List<ResolvedItemBinding> explicitItems) {
        this.models = HashMap.newHashMap(explicitItems.size());
        this.identifiers = HashSet.newHashSet(explicitItems.size());
        for (ResolvedItemBinding item : explicitItems) {
            this.models.putIfAbsent(new ClientModel(item.clientItemType(), item.itemModel()), item.bedrockId());
            this.identifiers.add(item.bedrockId());
            Integer modelData = item.clientProperties().headModelData();
            if (modelData != null) {
                this.headOverrides.computeIfAbsent(item.clientItemType(), ignored -> new HashMap<>()).put(modelData.floatValue(), item);
            }
        }
    }

    Key identifier(Key itemType, Key itemModel) {
        return this.models.get(new ClientModel(itemType, itemModel));
    }

    boolean containsModel(Key itemType, Key itemModel) {
        return this.models.containsKey(new ClientModel(itemType, itemModel));
    }

    ItemModelDefinitionBinding bindHeadOverrides(Key itemType, ItemModelDefinitionBinding definition) {
        Map<Float, ResolvedItemBinding> overrides = this.headOverrides.get(itemType);
        return overrides == null ? definition : definition.withHeadOverrides(overrides);
    }

    boolean add(ResolvedItemBinding item) {
        if (!this.identifiers.add(item.bedrockId())) {
            return false;
        }
        this.models.putIfAbsent(new ClientModel(item.clientItemType(), item.itemModel()), item.bedrockId());
        return true;
    }

    private record ClientModel(Key itemType, Key itemModel) {
    }
}
