package net.momirealms.craftengine.core.pack.bedrock.item.plan;

import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class ItemRegistrationIndex {
    // 按 Java 客户端收到的物品类型和 item_model 查找该组合首次注册的基岩物品 ID，供后续绑定复用。
    private final Map<ClientModel, Key> models;
    // 记录所有已占用的基岩物品 ID，包括共用同一模型组合的不同物品 ID，用于检查注册冲突。
    private final Set<Key> identifiers;
    private final Set<Key> entityOnlyItems = new HashSet<>();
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

    @Nullable
    Key reuse(Key itemType, Key itemModel, boolean entityOnly) {
        Key id = this.models.get(new ClientModel(itemType, itemModel));
        // 不同来源的模型可能在发包转换后合并。只有新建的独占骨骼能复用实体染色，共用后不能再标记为独占。
        if (id != null && !entityOnly) {
            this.entityOnlyItems.remove(id);
        }
        return id;
    }

    Set<Key> exclusiveBoneItems(Map<Key, Set<Key>> entityModels) {
        // 发包模型合并完成后再检查所有归属，跨插件共用的骨骼仍保留普通展示。
        this.entityOnlyItems.removeIf(item -> !singleBoneIntegration(entityModels.get(item)));
        return this.entityOnlyItems;
    }

    private static boolean singleBoneIntegration(Set<Key> owners) {
        Iterator<Key> iterator = owners.iterator();
        String namespace = iterator.next().namespace();
        if (!namespace.equals("modelengine") && !namespace.equals("bettermodel")) {
            return false;
        }
        while (iterator.hasNext()) {
            if (!namespace.equals(iterator.next().namespace())) {
                return false;
            }
        }
        return true;
    }

    ItemModelDefinitionBinding bindHeadOverrides(Key itemType, ItemModelDefinitionBinding definition) {
        Map<Float, ResolvedItemBinding> overrides = this.headOverrides.get(itemType);
        return overrides == null ? definition : definition.withHeadOverrides(overrides);
    }

    boolean add(ResolvedItemBinding item, boolean entityOnly) {
        Key id = item.bedrockId();
        if (!this.identifiers.add(id)) {
            return false;
        }
        this.models.putIfAbsent(new ClientModel(item.clientItemType(), item.itemModel()), id);
        if (entityOnly) {
            this.entityOnlyItems.add(id);
        }
        return true;
    }

    private record ClientModel(Key itemType, Key itemModel) {
    }
}
