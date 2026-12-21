package net.momirealms.craftengine.core.pack.bedrock.item.plan;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

final class CompositeItemVariants {
    @FunctionalInterface
    interface Cursor {
        @Nullable
        ItemBindingRule next();
    }

    @FunctionalInterface
    interface Factory {
        Cursor open(int index, List<ItemBindingCondition> prefix);
    }

    private final Layer[] layers;
    private final Factory factory;
    private final String path;
    private final List<ItemBindingRule> parts = new ArrayList<>();
    private List<ItemBindingCondition> conditions;
    private int depth;

    CompositeItemVariants(int count, Factory factory, String path, List<ItemBindingCondition> conditions) {
        this.layers = new Layer[count];
        this.factory = factory;
        this.path = path;
        this.conditions = conditions;
    }

    @Nullable
    ItemBindingRule next() {
        // 每层保留下一分支的位置。返回一个变体前只回退一层，下次从该处继续。
        while (this.depth >= 0) {
            if (this.depth == this.layers.length) {
                ItemBindingRule variant = new ItemBindingRule(this.conditions, new ItemRenderTarget.Composite(this.parts), List.of(), this.path);
                this.backtrack();
                return variant;
            }
            Layer layer = this.layers[this.depth];
            if (layer == null) {
                // 一个游标只属于当前前缀，回溯更换前缀时重新剪枝，避免缓存整个子组合。
                layer = new Layer(this.factory.open(this.depth, this.conditions), this.conditions, this.parts.size());
                this.layers[this.depth] = layer;
            }
            ItemBindingRule choice = layer.cursor().next();
            if (choice == null) {
                this.layers[this.depth] = null;
                this.backtrack();
                continue;
            }
            List<ItemBindingCondition> combined = ItemConditionIntersection.intersect(this.conditions, choice.conditions());
            if (combined != null) {
                this.append(choice);
                this.conditions = combined;
                this.depth++;
            }
        }
        return null;
    }

    private void backtrack() {
        if (--this.depth >= 0) {
            Layer layer = this.layers[this.depth];
            this.conditions = layer.previous();
            while (this.parts.size() > layer.partCount()) {
                this.parts.removeLast();
            }
        }
    }

    @SuppressWarnings("DeconstructionCanBeUsed")
    private void append(ItemBindingRule choice) {
        if (choice.target() instanceof ItemRenderTarget.Composite composite) {
            this.parts.addAll(composite.parts());
        } else if (choice.target() != ItemRenderTarget.Builtin.EMPTY) {
            this.parts.add(choice.conditions().isEmpty() ? choice : new ItemBindingRule(List.of(), choice.target(), choice.transformations(), choice.sourcePath()));
        }
    }

    private record Layer(Cursor cursor, List<ItemBindingCondition> previous, int partCount) {
    }
}
