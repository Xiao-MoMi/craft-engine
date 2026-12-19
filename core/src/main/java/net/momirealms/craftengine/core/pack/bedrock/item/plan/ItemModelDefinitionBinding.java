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

public record ItemModelDefinitionBinding(Key definitionId,
                                         boolean handAnimationOnSwap,
                                         boolean oversizedInGui,
                                         float swapAnimationScale,
                                         List<ItemBindingRule> rules,
                                         List<ItemBindingCondition> identityConditions) {
    private static final CustomModelDataRangeDispatchProperty MODEL_DATA_ID = new CustomModelDataRangeDispatchProperty(0);

    public ItemModelDefinitionBinding(Key definitionId, boolean handAnimationOnSwap, boolean oversizedInGui, float swapAnimationScale, List<ItemBindingRule> rules) {
        this(definitionId, handAnimationOnSwap, oversizedInGui, swapAnimationScale, rules, List.of());
    }

    public ItemModelDefinitionBinding {
        if (!(rules instanceof DeferredItemRules)) {
            rules = List.copyOf(rules);
        }
        identityConditions = List.copyOf(identityConditions);
    }

    public void prepareRules(int limit, Consumer<List<ItemBindingRule>> check) {
        if (this.rules instanceof DeferredItemRules deferred) {
            deferred.prepare(limit, check);
        } else if (this.rules.size() > limit) {
            check.accept(this.rules.subList(0, limit + 1));
        }
    }

    ItemModelDefinitionBinding filter(Predicate<ItemBindingCondition> allowed) {
        List<ItemBindingRule> filtered;
        if (this.rules instanceof DeferredItemRules deferred) {
            filtered = deferred.map(allowed, UnaryOperator.identity());
        } else {
            Predicate<ItemBindingCondition> rejected = allowed.negate();
            filtered = new ArrayList<>(this.rules.size());
            for (ItemBindingRule rule : this.rules) {
                if (!rule.hasCondition(rejected)) {
                    filtered.add(rule);
                }
            }
        }
        return new ItemModelDefinitionBinding(this.definitionId, this.handAnimationOnSwap, this.oversizedInGui, this.swapAnimationScale, filtered, this.identityConditions);
    }

    @Nullable
    public ItemBindingRule firstMatchingRule(Predicate<ItemBindingCondition> filter, Predicate<ItemBindingRule> accept) {
        if (this.rules instanceof DeferredItemRules deferred) {
            return deferred.first(filter, accept);
        }
        for (ItemBindingRule rule : this.rules) {
            if (rule.conditions().stream().allMatch(filter) && accept.test(rule)) {
                return rule;
            }
        }
        return null;
    }

    public boolean hasPlayerHead() {
        for (ItemBindingRule rule : this.rules) {
            if (rule.target().hasPlayerHead()) {
                return true;
            }
        }
        return false;
    }

    ItemModelDefinitionBinding withHeadSkin(Key skin) {
        return this.mapRules(rule -> bindHeadSkin(rule, skin));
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
            ItemBindingRule bound = bindHeadSkin(rule, source.clientProperties().headTexture());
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
        List<ItemBindingRule> updated = this.rules instanceof DeferredItemRules deferred
                ? deferred.map(null, mapper) : mapRules(this.rules, mapper);
        return updated == this.rules ? this : new ItemModelDefinitionBinding(
                this.definitionId,
                this.handAnimationOnSwap,
                this.oversizedInGui,
                this.swapAnimationScale,
                updated,
                this.identityConditions
        );
    }

    ItemModelDefinitionBinding withModelDataId(int id) {
        List<ItemBindingRule> reachable;
        if (this.rules instanceof DeferredItemRules deferred) {
            reachable = deferred.map(condition -> acceptsModelDataId(condition, id), rule -> withModelDataId(rule, id));
        } else {
            reachable = new ArrayList<>();
            for (ItemBindingRule rule : this.rules) {
                ItemBindingRule bound = withModelDataId(rule, id);
                if (bound != null) {
                    reachable.add(bound);
                }
            }
        }
        // Geyser 的区间是左闭右开，相邻 float 之间没有其他可匹配的模型值。
        ItemBindingCondition exact = new ItemBindingCondition.NumericRange(MODEL_DATA_ID, 1F, (float) id, Math.nextUp((float) id));
        return new ItemModelDefinitionBinding(this.definitionId, this.handAnimationOnSwap, this.oversizedInGui, this.swapAnimationScale, reachable, List.of(exact));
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
    private static ItemBindingRule bindHeadSkin(ItemBindingRule rule, Key skin) {
        ItemRenderTarget target = rule.target();
        if (target instanceof ItemRenderTarget.Model model && model.dynamicHead()) {
            target = new ItemRenderTarget.Model(model.model(), model.tints(), skin);
        } else if (target instanceof ItemRenderTarget.Composite composite) {
            List<ItemBindingRule> parts = mapRules(composite.parts(), part -> bindHeadSkin(part, skin));
            if (parts != composite.parts()) {
                target = new ItemRenderTarget.Composite(parts);
            }
        }
        return target == rule.target() ? rule : new ItemBindingRule(rule.conditions(), target, rule.transformations(), rule.sourcePath());
    }

    private static List<ItemBindingRule> mapRules(List<ItemBindingRule> rules, UnaryOperator<ItemBindingRule> mapper) {
        List<ItemBindingRule> result = rules;
        for (int index = 0; index < rules.size(); index++) {
            ItemBindingRule rule = rules.get(index);
            ItemBindingRule bound = mapper.apply(rule);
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
