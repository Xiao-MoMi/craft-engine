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
import java.util.function.Consumer;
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
        } catch (Throwable t) {
            throw new IOException("Failed to parse item definition " + definitionId + " at " + ResourcePackUtils.itemDefinitionPath(definitionId) + ": " + t.getMessage(), t);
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
            Builder builder = new Builder(filter, output);
            if (nativeRangeFallback) {
                builder.range((RangeDispatchItemModel) definition.model(), "$.model", false);
            } else {
                builder.visit(definition.model(), "$.model");
            }
        });
        return new ItemModelDefinitionBinding(definitionId, definition.handAnimationOnSwap(), definition.oversizedInGui(), definition.swapAnimationScale(), deferred ? rules : rules.list());
    }

    private static final class Builder {
        private final List<ItemBindingCondition> conditions = new ObjectArrayList<>();
        private final List<Transformation> transformations = new ObjectArrayList<>();
        private final Predicate<ItemBindingCondition> filter;
        private final Consumer<ItemBindingRule> output;

        private Builder(@Nullable Predicate<ItemBindingCondition> filter, Consumer<ItemBindingRule> output) {
            this.filter = filter;
            this.output = output;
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
                case ConditionItemModel condition -> {
                    this.branch(new ItemBindingCondition.BooleanMatch(condition.property(), true), condition.onTrue(), path + ".on_true");
                    this.branch(new ItemBindingCondition.BooleanMatch(condition.property(), false), condition.onFalse(), path + ".on_false");
                }
                case SelectItemModel select -> this.select(select, path);
                case RangeDispatchItemModel range -> this.range(range, path, true);
                case CompositeItemModel composite -> this.composite(composite, path);
                default -> throw new IllegalArgumentException("Unsupported item model at " + path + ": " + model.getClass().getName());
            }
            if (transformation != null) {
                this.transformations.removeLast();
            }
        }

        private void composite(CompositeItemModel composite, String path) {
            List<DeferredItemRules> layers = new ObjectArrayList<>(composite.models().size());
            List<Transformation> inherited = List.copyOf(this.transformations);
            for (int i = 0; i < composite.models().size(); i++) {
                ItemModel model = composite.models().get(i);
                String layerPath = path + ".models[" + i + "]";
                layers.add(new DeferredItemRules((ignored, output) -> {
                    Builder layer = new Builder(this.filter, output);
                    layer.transformations.addAll(inherited);
                    layer.visit(model, layerPath);
                }));
            }
            new CompositeItemVariants(layers, path, this.output).expand(this.conditions);
        }

        private void select(SelectItemModel select, String path) {
            List<JsonElement> allValues = new ObjectArrayList<>();
            int index = 0;
            for (Map.Entry<Either<JsonElement, List<JsonElement>>, ItemModel> entry : select.whenMap().entrySet()) {
                List<JsonElement> values = entry.getKey().map(List::of, list -> list);
                allValues.addAll(values);
                this.branch(
                        new ItemBindingCondition.SelectMatch(select.property(), values, false),
                        entry.getValue(),
                        path + ".cases[" + index++ + "].model"
                );
            }
            this.branch(
                    new ItemBindingCondition.SelectMatch(select.property(), allValues, true),
                    select.fallBack(),
                    path + ".fallback"
            );
        }

        private void range(RangeDispatchItemModel range, String path, boolean includeFallback) {
            List<IndexedEntry> entries = new ObjectArrayList<>(range.entries().size());
            for (int i = 0; i < range.entries().size(); i++) {
                entries.add(new IndexedEntry(i, range.entries().get(i)));
            }
            entries.sort(Comparator.comparingDouble(entry -> entry.entry().threshold()));
            // fallback 覆盖第一个阈值之前，每个条目覆盖从自身阈值到下一阈值的左闭右开区间
            if (includeFallback) {
                Float firstThreshold = entries.isEmpty() ? null : entries.getFirst().entry().threshold();
                this.branch(new ItemBindingCondition.NumericRange(
                                range.property(),
                                range.scale(),
                                null,
                                firstThreshold
                        ),
                        range.fallBack(),
                        path + ".fallback"
                );
            }
            for (int i = 0; i < entries.size(); i++) {
                IndexedEntry indexed = entries.get(i);
                float threshold = indexed.entry().threshold();
                Float nextThreshold = i + 1 < entries.size() ? entries.get(i + 1).entry().threshold() : null;
                // A later equal threshold wins; only the last entry has a non-empty interval.
                if (nextThreshold != null && threshold == nextThreshold) {
                    continue;
                }
                this.branch(new ItemBindingCondition.NumericRange(
                                range.property(),
                                range.scale(),
                                threshold,
                                nextThreshold
                        ),
                        indexed.entry().model(),
                        path + ".entries[" + indexed.index() + "].model"
                );
            }
        }

        private void branch(ItemBindingCondition condition, ItemModel model, String path) {
            // 沿 Java 条件树累积从根到当前分支的条件，供叶子规则记录。遍历兄弟分支前恢复父节点的条件
            if (this.filter != null && !this.filter.test(condition)) {
                return;
            }
            this.conditions.add(condition);
            this.visitOrMissing(model, path);
            this.conditions.removeLast();
        }

        private void visitOrMissing(ItemModel model, String path) {
            if (model == null) {
                this.emit(ItemRenderTarget.Builtin.MISSING, path);
            } else {
                this.visit(model, path);
            }
        }

        private void emit(ItemRenderTarget target, String path) {
            this.output.accept(new ItemBindingRule(this.conditions, target, this.transformations, path));
        }
    }

    private record IndexedEntry(int index, RangeDispatchItemModel.Entry entry) {
    }
}
