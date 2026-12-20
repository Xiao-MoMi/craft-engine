package net.momirealms.craftengine.core.pack.bedrock.item.plan;

import net.momirealms.craftengine.core.pack.model.definition.rangedisptach.CustomModelDataRangeDispatchProperty;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

public record ItemModelDefinitionBinding(DeferredItemRules deferredRules, List<ItemBindingCondition> identityConditions) {
    private static final CustomModelDataRangeDispatchProperty MODEL_DATA_ID = new CustomModelDataRangeDispatchProperty(0);

    public ItemModelDefinitionBinding {
        identityConditions = List.copyOf(identityConditions);
    }

    public List<ItemBindingRule> rules() {
        return this.deferredRules;
    }

    public void prepareRules(int limit, Consumer<List<ItemBindingRule>> check) {
        this.deferredRules.prepare(limit, check);
    }

    ItemModelDefinitionBinding filter(Predicate<ItemBindingCondition> allowed) {
        return new ItemModelDefinitionBinding(this.deferredRules.map(allowed, UnaryOperator.identity()), this.identityConditions);
    }

    @Nullable
    public ItemBindingRule firstMatchingRule(Predicate<ItemBindingCondition> filter, Predicate<ItemBindingRule> accept) {
        return this.deferredRules.first(filter, accept);
    }

    public boolean hasPlayerHead() {
        for (ItemBindingRule rule : this.deferredRules) {
            if (rule.target().hasPlayerHead()) {
                return true;
            }
        }
        return false;
    }

    ItemModelDefinitionBinding bindHeads(@Nullable Key skin, @Nullable Key modelId) {
        return this.mapRules(rule -> bindHead(rule, skin, modelId));
    }

    ItemModelDefinitionBinding withHeadOverrides(Map<Float, ResolvedItemBinding> overrides) {
        return this.mapRules(rule -> {
            // CE 为独立物品模型生成的兼容分支以物品的 CMD 为下界，不应覆盖默认分支或其他阈值。
            if (rule.conditions().isEmpty()
                    || !(rule.conditions().getFirst() instanceof ItemBindingCondition.NumericRange range)
                    || !MODEL_DATA_ID.equals(range.property())
                    || range.scale() != 1
                    || range.minInclusive() == null) {
                return rule;
            }
            ResolvedItemBinding source = overrides.get(range.minInclusive());
            if (source == null) {
                return rule;
            }
            ItemBindingRule bound = bindHead(rule, source.clientProperties().headTexture(), source.itemId());
            if (bound == rule || source.definition().firstMatchingRule(condition -> true, candidate -> sameModel(candidate.target(), bound.target())) == null) {
                return rule;
            }
            return bound;
        });
    }

    private static boolean sameModel(ItemRenderTarget original, ItemRenderTarget override) {
        if (!(original instanceof ItemRenderTarget.Composite(List<ItemBindingRule> first)) || !(override instanceof ItemRenderTarget.Composite(List<ItemBindingRule> second))) {
            return original.equals(override);
        }
        // 同一组合模型在独立定义与 CMD 下的子规则路径不同，只比较各层渲染目标。
        if (first.size() != second.size()) {
            return false;
        }
        for (int i = 0; i < first.size(); i++) {
            if (!first.get(i).target().equals(second.get(i).target())) {
                return false;
            }
        }
        return true;
    }

    private ItemModelDefinitionBinding mapRules(UnaryOperator<ItemBindingRule> mapper) {
        return new ItemModelDefinitionBinding(this.deferredRules.map(null, mapper), this.identityConditions);
    }

    ItemModelDefinitionBinding withModelDataId(int id) {
        DeferredItemRules reachable = this.deferredRules.map(condition -> acceptsModelDataId(condition, id), rule -> withModelDataId(rule, id));
        // Geyser 的区间是左闭右开，相邻 float 之间没有其他可匹配的模型值。
        ItemBindingCondition exact = new ItemBindingCondition.NumericRange(MODEL_DATA_ID, 1F, (float) id, Math.nextUp((float) id));
        return new ItemModelDefinitionBinding(reachable, List.of(exact));
    }

    private static boolean acceptsModelDataId(ItemBindingCondition condition, int id) {
        return !(condition instanceof ItemBindingCondition.NumericRange range) || !MODEL_DATA_ID.equals(range.property()) || range.matches(id);
    }

    @Nullable
    private static ItemBindingRule withModelDataId(ItemBindingRule rule, int id) {
        if (rule.hasCondition(condition -> !acceptsModelDataId(condition, id))) {
            return null;
        }
        List<ItemBindingCondition> remaining = rule.conditions().stream()
                .filter(condition -> !(condition instanceof ItemBindingCondition.NumericRange range && MODEL_DATA_ID.equals(range.property())))
                .toList();
        return new ItemBindingRule(remaining, rule.target(), rule.transformations(), rule.sourcePath());
    }

    @SuppressWarnings("DeconstructionCanBeUsed")
    @Nullable
    private static ItemBindingRule bindHead(ItemBindingRule rule, @Nullable Key skin, @Nullable Key modelId) {
        ItemRenderTarget target = rule.target();
        if (target instanceof ItemRenderTarget.Model model && model.dynamicHead() && model.headModel() == null) {
            if (skin != null) {
                target = new ItemRenderTarget.Model(model.model(), model.tints(), skin);
            } else if (modelId != null) {
                target = new ItemRenderTarget.Model(model.model(), model.tints(), model.headSkin(), true, modelId);
            } else {
                return null;
            }
        } else if (target instanceof ItemRenderTarget.Composite composite) {
            List<ItemBindingRule> parts = mapRules(composite.parts(), part -> bindHead(part, skin, modelId));
            if (parts == null) {
                return null;
            }
            if (parts != composite.parts()) {
                target = new ItemRenderTarget.Composite(parts);
            }
        }
        return target == rule.target() ? rule : new ItemBindingRule(rule.conditions(), target, rule.transformations(), rule.sourcePath());
    }

    @Nullable
    private static List<ItemBindingRule> mapRules(List<ItemBindingRule> rules, UnaryOperator<ItemBindingRule> mapper) {
        List<ItemBindingRule> result = rules;
        for (int index = 0; index < rules.size(); index++) {
            ItemBindingRule rule = rules.get(index);
            ItemBindingRule bound = mapper.apply(rule);
            if (bound == null) {
                return null;
            }
            if (bound != rule) {
                if (result == rules) {
                    result = new ArrayList<>(rules);
                }
                result.set(index, bound);
            }
        }
        return result;
    }
}
