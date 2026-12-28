package net.momirealms.craftengine.core.pack.bedrock.item.render;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.momirealms.craftengine.core.entity.display.ItemDisplayContext;
import net.momirealms.craftengine.core.item.component.DataComponentKeys;
import net.momirealms.craftengine.core.pack.bedrock.item.plan.*;
import net.momirealms.craftengine.core.pack.bedrock.item.visual.BedrockDyedItem;
import net.momirealms.craftengine.core.pack.bedrock.model.BedrockModelTransform;
import net.momirealms.craftengine.core.pack.bedrock.model.JavaModel;
import net.momirealms.craftengine.core.pack.bedrock.model.JavaModelResolver;
import net.momirealms.craftengine.core.pack.bedrock.model.JavaModelResources;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;
import java.util.Map;

record BedrockItemPresentation(ResolvedItemBinding item,
                               Key id,
                               List<ItemBindingCondition> conditions, // 决定这个物品栈用哪个基岩 ID
                               Map<ItemDisplayContext, List<ItemBindingRule>> rulesByContext, // 当前变体各显示位置的模型规则，包含使用阶段
                               Map<ItemDisplayContext, ItemBindingRule> idleRules, // 这个字段可以由 rulesByContext 算出，加在这里是为了减少重复扫描规则列表
                               BedrockItemRenderStrategy strategy,
                               boolean explicitViews,
                               boolean separateWorldViews) {

    static Plan plan(ResolvedItemBinding source, JavaModelResources resources, int limit) throws IOException {
        List<? extends BedrockItemRenderStrategy> strategies = BedrockItemRenderStrategy.forItem(source);
        // 共用 Java 模型的物品可能采用不同的使用策略，不能把剪枝结果写回共享定义。
        ResolvedItemBinding item = source.filterRules(condition -> DisplayContextVariants.renderable(condition, strategies));
        item.definition().prepareRules(limit, prefix -> {
            boolean explicit = DisplayContextVariants.usesDisplayContext(prefix);
            int remaining = limit;
            for (BedrockItemRenderStrategy strategy : strategies) {
                // 只用真实可达的注册组合证明超限，显示场景、使用阶段和受限模型数据仍按原规则求交。
                remaining -= DisplayContextVariants.collect(item, prefix, strategy, explicit, remaining, true).size();
            }
        });
        List<ItemBindingRule> rules = item.definition().rules();
        boolean explicitViews = DisplayContextVariants.usesDisplayContext(rules);
        List<List<DisplayContextVariants.Variant>> byStrategy = new ObjectArrayList<>(strategies.size());
        int remaining = limit;
        for (BedrockItemRenderStrategy strategy : strategies) {
            List<DisplayContextVariants.Variant> variants = DisplayContextVariants.collect(item, rules, strategy, explicitViews, remaining, false);
            byStrategy.add(variants);
            remaining -= variants.size();
        }
        boolean separateWorldViews = explicitViews || item.definition().hasPlayerHead() || hasDifferentPartTransforms(item, resources.models());
        ItemFeatures features = ItemFeatures.from(item, resources);
        boolean contextual = separateWorldViews
                || strategies.getFirst() != BedrockItemRenderStrategy.DEFAULT
                || item.useBehavior().animation() != ItemBehaviorDescription.UseAnimation.NONE
                || features.hasEquipmentAsset()
                || hasUseConditions(rules)
                || features.hasDye()
                || requiresAffineBones(rules);

        Key base = item.bedrockId();
        List<BedrockItemPresentation> result = new ObjectArrayList<>(limit - remaining);
        // 大多数物品只有一个策略；弩按未装填、箭、烟花拆成三个策略，分别限定注册状态和渲染行为
        for (int i = 0, size1 = strategies.size(); i < size1; i++) {
            BedrockItemRenderStrategy strategy = strategies.get(i);
            // 将各显示位置的耐久、组件等物品栈条件求交，组合出可同时成立的注册变体
            // 一个变体包含所有显示位置的规则列表，拉弓等使用阶段仍保留在列表中，不在这里单独注册
            List<DisplayContextVariants.Variant> variants = byStrategy.get(i);
            for (int index = 0, count = variants.size(); index < count; index++) {
                Key id = strategy.variantId(count == 1 ? base : base.withSameNamespace(base.value() + "_v" + index));
                DisplayContextVariants.Variant variant = variants.get(index);
                result.add(new BedrockItemPresentation(item, id, variant.conditions(), variant.rules(), variant.idleRules(strategy), strategy, explicitViews, separateWorldViews));
            }
        }

        return new Plan(item, contextual, features, result);
    }

    static boolean hasUseConditions(List<ItemBindingRule> rules) {
        for (ItemBindingRule rule : rules) {
            if (rule.hasCondition(BedrockItemAttachables::isUseCondition)) {
                return true;
            }
        }
        return false;
    }

    @SuppressWarnings("DeconstructionCanBeUsed")
    private static boolean requiresAffineBones(List<ItemBindingRule> rules) {
        for (ItemBindingRule rule : rules) {
            if (!rule.transformations().isEmpty() && !BedrockModelTransform.canBakeCubes(BedrockModelTransform.compose(rule.transformations()))) {
                return true;
            }
            if (rule.target() instanceof ItemRenderTarget.Composite composite && requiresAffineBones(composite.parts())) {
                return true;
            }
        }
        return false;
    }

    int sharedModelIdleIndex() {
        // 专用弓弩生成器要求所有位置共用一组普通模型；显式场景规则不能以 GUI 规则代替手持规则。
        if (this.explicitViews) {
            return -1;
        }
        ItemBindingRule idle = this.idleRules.get(ItemDisplayContext.GUI);
        List<ItemBindingRule> rules = this.rulesByContext.get(ItemDisplayContext.GUI);
        int index = -1;
        for (int i = 0; i < rules.size(); i++) {
            ItemBindingRule rule = rules.get(i);
            if (!(rule.target() instanceof ItemRenderTarget.Model)) {
                return -1;
            }
            // idle 保留原规则的实例；这里定位已选中的分支，而非寻找结构相等的另一条规则。
            if (rule == idle) {
                index = i;
            }
        }
        return index;
    }

    @SuppressWarnings("DeconstructionCanBeUsed")
    private static boolean hasDifferentPartTransforms(ResolvedItemBinding item, JavaModelResolver models) throws IOException {
        for (ItemBindingRule rule : item.definition().rules()) {
            if (rule.target() instanceof ItemRenderTarget.Composite composite) {
                JavaModel first = null;
                for (ItemBindingRule part : composite.parts()) {
                    if (part.target() instanceof ItemRenderTarget.Model target) {
                        JavaModel model = target.resolve(models);
                        if (first == null) {
                            first = model;
                        } else if (!first.display().equals(model.display())) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    // contextual 决定生成路径；variants 为空表示没有输出，始终返回有效计划而非 null
    record Plan(ResolvedItemBinding item, boolean contextual, ItemFeatures features, List<BedrockItemPresentation> variants) {
    }

    record ItemFeatures(@Nullable String equipmentSlot, @Nullable Key equipmentAssetId, boolean hasDye) {

        static ItemFeatures from(ResolvedItemBinding item, JavaModelResources resources) {
            boolean hasDye = BedrockDyedItem.hasDye(item.definition().rules());
            JsonElement equippable = item.clientProperties().components().get(DataComponentKeys.EQUIPPABLE);
            if (!(equippable instanceof JsonObject equipment)) {
                return new ItemFeatures(null, null, hasDye);
            }
            String slot = equipment.get("slot").getAsString();
            JsonElement assetId = equipment.get("asset_id");
            Key asset = assetId == null || assetId.isJsonNull() ? null : Key.of(assetId.getAsString());
            // A standalone Java helmet uses its generated item model instead of an equipment asset.
            if (asset == null && "head".equals(slot)) {
                asset = resources.helmetAsset(item.itemModel());
            }
            return new ItemFeatures(slot, asset, hasDye);
        }

        boolean hasEquipmentAsset() {
            return this.equipmentAssetId != null;
        }

        boolean usesHeadModel() {
            // 帽子可直接用物品模型生成 _view_head，声明装备外观的头盔使用装备贴图
            return !this.hasEquipmentAsset() && "head".equals(this.equipmentSlot);
        }
    }
}
