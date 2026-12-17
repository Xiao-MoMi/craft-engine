package net.momirealms.craftengine.core.pack.bedrock.item.plan;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.datafixers.util.Either;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.momirealms.craftengine.core.pack.bedrock.JavaResourcePack;
import net.momirealms.craftengine.core.pack.model.definition.*;
import net.momirealms.craftengine.core.pack.model.definition.special.HeadSpecialModel;
import net.momirealms.craftengine.core.pack.model.definition.special.PlayerHeadSpecialModel;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.ResourcePackUtils;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;

public final class ItemModelBindingCompiler {
    private static final Key DEFAULT_HEAD_TEXTURE = Key.minecraft("entity/player/wide/steve");

    private ItemModelBindingCompiler() {
    }

    public static Map<Key, ItemModelDefinitionBinding> compile(JavaResourcePack pack) throws IOException {
        Map<Key, ItemModelDefinitionBinding> bindings = new LinkedHashMap<>();
        for (Map.Entry<Key, JsonObject> entry : pack.itemDefinitions().entrySet()) {
            bindings.put(entry.getKey(), compile(entry.getKey(), entry.getValue()));
        }
        return bindings;
    }

    static Function<Key, ItemModelDefinitionBinding> lazy(JavaResourcePack pack) throws IOException {
        pack.validateItemDefinitions();
        Map<Key, ItemModelDefinitionBinding> bindings = new HashMap<>();
        return key -> bindings.computeIfAbsent(key, id -> {
            String path = ResourcePackUtils.itemDefinitionPath(id);
            if (!pack.hasCustomResource(path)) {
                return null;
            }
            try {
                return defer(id, readDefinition(id, pack.readJson(path)), false);
            } catch (IOException exception) {
                throw new UncheckedIOException(exception);
            }
        });
    }

    public static ItemModelDefinitionBinding compile(Key definitionId, JsonObject json) throws IOException {
        return compile(definitionId, readDefinition(definitionId, json), false);
    }

    static ModernItemModel readDefinition(Key definitionId, JsonObject json) throws IOException {
        try {
            return ModernItemModel.fromJson(json);
        } catch (RuntimeException exception) {
            throw new IOException("Failed to parse item definition " + definitionId + " at " + ResourcePackUtils.itemDefinitionPath(definitionId) + ": " + exception.getMessage(), exception);
        }
    }

    static ItemModelDefinitionBinding compile(Key definitionId, ModernItemModel definition, boolean nativeRangeFallback) {
        return compile(definitionId, definition, nativeRangeFallback, false);
    }

    static ItemModelDefinitionBinding defer(Key definitionId, ModernItemModel definition, boolean nativeRangeFallback) {
        return compile(definitionId, definition, nativeRangeFallback, true);
    }

    private static ItemModelDefinitionBinding compile(Key definitionId, ModernItemModel definition, boolean nativeRangeFallback, boolean deferred) {
        DeferredItemRules rules = new DeferredItemRules((filter, output) -> {
            Builder builder = new Builder(filter, List.of(), new IdentityHashMap<>(2));
            if (nativeRangeFallback) {
                builder.range((RangeDispatchItemModel) definition.model(), "$.model", false);
            } else {
                builder.visit(definition.model(), "$.model");
            }
            ItemBindingRule rule;
            while ((rule = builder.next()) != null) {
                output.accept(rule);
            }
        });
        return new ItemModelDefinitionBinding(definitionId, definition.handAnimationOnSwap(), definition.oversizedInGui(), definition.swapAnimationScale(), deferred ? rules : rules.list());
    }

    private static final class Builder implements CompositeItemVariants.Cursor {
        private final List<ItemBindingCondition> conditions = new ObjectArrayList<>();
        private final List<Transformation> transformations = new ObjectArrayList<>();
        private final Predicate<ItemBindingCondition> filter;
        private final List<ItemBindingCondition> inherited;
        private final Map<RangeDispatchItemModel, List<IndexedEntry>> ranges;
        private final List<Branches> pending = new ObjectArrayList<>();
        private CompositeItemVariants composite;
        private ItemBindingRule leaf;

        private Builder(@Nullable Predicate<ItemBindingCondition> filter, List<ItemBindingCondition> inherited, Map<RangeDispatchItemModel, List<IndexedEntry>> ranges) {
            this.filter = filter;
            this.inherited = inherited;
            this.ranges = ranges;
        }

        @Nullable
        @Override
        public ItemBindingRule next() {
            while (this.leaf == null) {
                if (this.composite != null) {
                    ItemBindingRule rule = this.composite.next();
                    if (rule != null) {
                        return rule;
                    }
                    this.composite = null;
                }
                if (this.pending.isEmpty()) {
                    return null;
                }
                Branches branches = this.pending.getLast();
                Branch branch = branches.next();
                if (branch == null) {
                    this.pending.removeLast();
                    continue;
                }
                if (this.filter != null && !this.filter.test(branch.condition())) {
                    continue;
                }
                if (!this.inherited.isEmpty() && !ItemConditionIntersection.compatible(this.inherited, branch.condition())) {
                    continue;
                }
                // 恢复兄弟分支的共同前缀，只展开当前需要的分支。
                while (this.conditions.size() > branches.conditionCount) {
                    this.conditions.removeLast();
                }
                while (this.transformations.size() > branches.transformationCount) {
                    this.transformations.removeLast();
                }
                this.conditions.add(branch.condition());
                if (branch.model() == null) {
                    this.emit(ItemRenderTarget.Builtin.MISSING, branch.path());
                } else {
                    this.visit(branch.model(), branch.path());
                }
            }
            ItemBindingRule rule = this.leaf;
            this.leaf = null;
            return rule;
        }

        private void visit(ItemModel model, String path) {
            Transformation transformation = switch (model) {
                case BaseItemModel base -> base.transformation();
                case ConditionItemModel condition -> condition.transformation();
                case SelectItemModel select -> select.transformation();
                case RangeDispatchItemModel range -> range.transformation();
                case CompositeItemModel composite -> composite.transformation();
                case SpecialItemModel special -> special.transformation();
                default -> null;
            };
            if (transformation != null) {
                this.transformations.add(transformation);
            }
            // 条件和变换在当前组合层内累积；组合的外层条件和变换保留在组合规则上。
            switch (model) {
                case BaseItemModel base -> this.emit(new ItemRenderTarget.Model(base.path(), base.tints()), path);
                case SpecialItemModel special -> {
                    if (special.specialModel() instanceof PlayerHeadSpecialModel || (special.specialModel() instanceof HeadSpecialModel head && head.kind().equals("player") && head.texture() == null)) {
                        this.emit(new ItemRenderTarget.Model(special.base(), List.of(), DEFAULT_HEAD_TEXTURE), path);
                    } else {
                        this.emit(new ItemRenderTarget.Special(special.base(), special.specialModel()), path);
                    }
                }
                case EmptyItemModel ignored -> this.emit(ItemRenderTarget.Builtin.EMPTY, path);
                case BundleSelectedItemModel ignored -> this.emit(ItemRenderTarget.Builtin.BUNDLE_SELECTED_ITEM, path);
                case ConditionItemModel condition -> this.pending.add(new Branches() {
                    @Nullable
                    @Override
                    Branch next() {
                        return switch (super.index++) {
                            case 0 -> new Branch(new ItemBindingCondition.BooleanMatch(condition.property(), true), condition.onTrue(), path + ".on_true");
                            case 1 -> new Branch(new ItemBindingCondition.BooleanMatch(condition.property(), false), condition.onFalse(), path + ".on_false");
                            default -> null;
                        };
                    }
                });
                case SelectItemModel select -> this.select(select, path);
                case RangeDispatchItemModel range -> this.range(range, path, true);
                case CompositeItemModel composite -> this.composite(composite, path);
                default -> throw new IllegalArgumentException("Unsupported item model at " + path + ": " + model.getClass().getName());
            }
        }

        private void composite(CompositeItemModel composite, String path) {
            List<ItemBindingCondition> local = ItemConditionIntersection.intersect(List.of(), this.conditions);
            if (local == null) {
                return;
            }
            this.composite = new CompositeItemVariants(composite.models().size(), (index, prefix) -> {
                List<ItemBindingCondition> inherited = this.inherited.isEmpty() ? prefix : ItemConditionIntersection.intersect(this.inherited, prefix);
                if (inherited == null) {
                    return () -> null;
                }
                Builder layer = new Builder(this.filter, inherited, this.ranges);
                layer.transformations.addAll(this.transformations);
                layer.visit(composite.models().get(index), path + ".models[" + index + "]");
                return layer;
            }, path, local);
        }

        private void select(SelectItemModel select, String path) {
            Iterator<Map.Entry<Either<JsonElement, List<JsonElement>>, ItemModel>> cases = select.whenMap().entrySet().iterator();
            this.pending.add(new Branches() {
                private final List<JsonElement> allValues = new ObjectArrayList<>();
                private boolean fallback;

                @Nullable
                @Override
                Branch next() {
                    if (cases.hasNext()) {
                        Map.Entry<Either<JsonElement, List<JsonElement>>, ItemModel> entry = cases.next();
                        List<JsonElement> values = entry.getKey().map(List::of, list -> list);
                        this.allValues.addAll(values);
                        return new Branch(new ItemBindingCondition.SelectMatch(select.property(), values, false), entry.getValue(), path + ".cases[" + super.index++ + "].model");
                    }
                    if (this.fallback) {
                        return null;
                    }
                    this.fallback = true;
                    return new Branch(new ItemBindingCondition.SelectMatch(select.property(), this.allValues, true), select.fallBack(), path + ".fallback");
                }
            });
        }

        private void range(RangeDispatchItemModel range, String path, boolean includeFallback) {
            this.pending.add(new RangeBranches(range, path, includeFallback));
        }

        private static List<IndexedEntry> sortedEntries(RangeDispatchItemModel range) {
            List<IndexedEntry> entries = new ObjectArrayList<>(range.entries().size());
            for (int i = 0; i < range.entries().size(); i++) {
                entries.add(new IndexedEntry(i, range.entries().get(i)));
            }
            entries.sort(Comparator.comparingDouble(entry -> entry.entry().threshold()));
            return entries;
        }

        private final class RangeBranches extends Branches {
            private final RangeDispatchItemModel range;
            private final String path;
            private final List<IndexedEntry> entries;
            private boolean fallback;
            private Float upper;

            private RangeBranches(RangeDispatchItemModel range, String path, boolean includeFallback) {
                this.range = range;
                this.path = path;
                this.fallback = includeFallback;
                this.entries = Builder.this.ranges.computeIfAbsent(range, Builder::sortedEntries);
                for (ItemBindingCondition condition : Builder.this.inherited) {
                    if (condition instanceof ItemBindingCondition.NumericRange prefix && prefix.scale() == range.scale() && prefix.property().equals(range.property())) {
                        this.upper = prefix.maxExclusive();
                        if (prefix.minInclusive() != null) {
                            this.seek(prefix.minInclusive());
                        }
                        break;
                    }
                }
            }

            private void seek(float minimum) {
                // 下界命中最后一个不大于它的阈值；相同阈值仍由最后一项生效。
                int low = 0;
                int high = this.entries.size();
                while (low < high) {
                    int middle = (low + high) >>> 1;
                    if (this.entries.get(middle).entry().threshold() <= minimum) {
                        low = middle + 1;
                    } else {
                        high = middle;
                    }
                }
                if (low > 0) {
                    super.index = low - 1;
                    this.fallback = false;
                }
            }

            @Nullable
            @Override
            Branch next() {
                if (this.fallback) {
                    this.fallback = false;
                    Float threshold = this.entries.isEmpty() ? null : this.entries.getFirst().entry().threshold();
                    return new Branch(new ItemBindingCondition.NumericRange(this.range.property(), this.range.scale(), null, threshold), this.range.fallBack(), this.path + ".fallback");
                }
                while (super.index < this.entries.size()) {
                    IndexedEntry indexed = this.entries.get(super.index++);
                    float threshold = indexed.entry().threshold();
                    if (this.upper != null && threshold >= this.upper) {
                        break;
                    }
                    Float next = super.index < this.entries.size() ? this.entries.get(super.index).entry().threshold() : null;
                    if (next != null && threshold == next) {
                        continue;
                    }
                    return new Branch(new ItemBindingCondition.NumericRange(this.range.property(), this.range.scale(), threshold, next), indexed.entry().model(), this.path + ".entries[" + indexed.index() + "].model");
                }
                return null;
            }
        }

        private abstract class Branches {
            private final int conditionCount = Builder.this.conditions.size();
            private final int transformationCount = Builder.this.transformations.size();
            int index;

            @Nullable
            abstract Branch next();
        }

        private void emit(ItemRenderTarget target, String path) {
            this.leaf = new ItemBindingRule(this.conditions, target, this.transformations, path);
        }
    }

    private record Branch(ItemBindingCondition condition, @Nullable ItemModel model, String path) {
    }

    private record IndexedEntry(int index, RangeDispatchItemModel.Entry entry) {
    }
}
