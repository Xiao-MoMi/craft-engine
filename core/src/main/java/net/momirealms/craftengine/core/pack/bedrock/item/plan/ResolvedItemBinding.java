package net.momirealms.craftengine.core.pack.bedrock.item.plan;

import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

import static net.momirealms.craftengine.bedrock.BedrockPackLayout.NAMESPACE;

public record ResolvedItemBinding(Key itemId,
                                  Key serverItemType,
                                  Key clientItemType,
                                  Key itemModel,
                                  ItemModelDefinitionBinding definition, // 可能为空，但是空的不会参与生成
                                  ItemBehaviorDescription clientBehavior,
                                  ItemRegistrationProperties clientProperties,
                                  boolean trimmableArmor) {

    public Key bedrockId() {
        return Key.of(NAMESPACE, this.itemId.namespace() + '/' + this.itemId.value());
    }

    public ResolvedItemBinding filterRules(Predicate<ItemBindingCondition> allowed) {
        return new ResolvedItemBinding(this.itemId, this.serverItemType, this.clientItemType, this.itemModel, this.definition.filter(allowed), this.clientBehavior, this.clientProperties, this.trimmableArmor);
    }

    public ItemBehaviorDescription.Use useBehavior() {
        return this.clientBehavior.use();
    }

    @Nullable
    public ItemBehaviorDescription.Ticks chargeDuration() {
        return this.useBehavior().chargeDuration();
    }
}
