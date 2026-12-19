package net.momirealms.craftengine.core.pack.bedrock.item;

import net.momirealms.craftengine.core.entity.display.ItemDisplayContext;
import net.momirealms.craftengine.core.pack.bedrock.item.plan.ItemBindingCondition;
import net.momirealms.craftengine.core.pack.bedrock.item.plan.ItemBindingRule;
import net.momirealms.craftengine.core.pack.bedrock.item.visual.BedrockItemDisplayBlocks;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

public record GeneratedItemVariant(
        Key id,
        List<ItemBindingCondition> conditions,
        @Nullable String iconTexture,
        @Nullable BedrockItemDisplayBlocks.DisplayBlock displayBlock,
        @Nullable Integer dyeColor,
        Map<ItemDisplayContext, ItemBindingRule> displayModels,
        @Nullable ItemDisplayContext worldView,
        @Nullable Key headId,
        Map<ItemDisplayContext, Integer> tintSources,
        boolean inventoryVisible
) {

    public GeneratedItemVariant(
            Key id,
            List<ItemBindingCondition> conditions,
            @Nullable String iconTexture,
            @Nullable BedrockItemDisplayBlocks.DisplayBlock displayBlock,
            @Nullable Integer dyeColor,
            Map<ItemDisplayContext, ItemBindingRule> displayModels,
            @Nullable ItemDisplayContext worldView,
            @Nullable Key headId
    ) {
        this(
                id,
                conditions,
                iconTexture,
                displayBlock,
                dyeColor,
                displayModels,
                worldView,
                headId,
                Map.of(),
                true
        );
    }

    public GeneratedItemVariant(Key id, List<ItemBindingCondition> conditions, @Nullable String iconTexture, @Nullable BedrockItemDisplayBlocks.DisplayBlock displayBlock, @Nullable Integer dyeColor) {
        this(
                id,
                conditions,
                iconTexture,
                displayBlock,
                dyeColor,
                Map.of(),
                null,
                null
        );
    }

    public GeneratedItemVariant withTintSources(Map<ItemDisplayContext, Integer> sources) {
        return new GeneratedItemVariant(
                this.id,
                this.conditions,
                this.iconTexture,
                this.displayBlock,
                this.dyeColor,
                this.displayModels,
                this.worldView,
                this.headId,
                Map.copyOf(sources),
                this.inventoryVisible
        );
    }

    public static GeneratedItemVariant icon(Key id, List<ItemBindingCondition> conditions, String texture) {
        return new GeneratedItemVariant(id, conditions, texture, null, null);
    }

    public static GeneratedItemVariant block(Key id, List<ItemBindingCondition> conditions, BedrockItemDisplayBlocks.DisplayBlock display) {
        return new GeneratedItemVariant(id, conditions, null, display, null);
    }

    public static GeneratedItemVariant worldAlias(GeneratedItemVariant visual, ItemDisplayContext view) {
        // 别名只替换指定世界场景的外观，沿用主变体的注册条件；不再生成自己的手持、头部或展示实体映射
        return new GeneratedItemVariant(
                visual.id(),
                visual.conditions(),
                visual.iconTexture(),
                visual.displayBlock(),
                visual.dyeColor(),
                Map.of(),
                view,
                null,
                visual.tintSources(),
                true
        );
    }

    public static GeneratedItemVariant displayContextItem(GeneratedItemVariant inventory, Map<ItemDisplayContext, ItemBindingRule> models, @Nullable Key headId) {
        return new GeneratedItemVariant(
                inventory.id(),
                inventory.conditions(),
                inventory.iconTexture(),
                inventory.displayBlock(),
                inventory.dyeColor(),
                models,
                null,
                headId,
                inventory.tintSources(),
                inventory.inventoryVisible()
        );
    }

    public boolean generated() {
        return this.iconTexture != null || this.displayBlock != null;
    }
}
