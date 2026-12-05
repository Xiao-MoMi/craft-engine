package net.momirealms.craftengine.core.pack.bedrock.item.plan;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.jetbrains.annotations.Nullable;

import java.util.AbstractList;
import java.util.Iterator;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

final class DeferredItemRules extends AbstractList<ItemBindingRule> {
    @FunctionalInterface
    interface Source {
        void emit(@Nullable Predicate<ItemBindingCondition> filter, Consumer<ItemBindingRule> output);
    }

    private final Source source;
    private volatile List<ItemBindingRule> resolved;

    DeferredItemRules(Source source) {
        this.source = source;
    }

    private void emit(@Nullable Predicate<ItemBindingCondition> filter, Consumer<ItemBindingRule> output) {
        List<ItemBindingRule> rules = this.resolved;
        if (rules == null) {
            this.source.emit(filter, output);
        } else if (filter == null) {
            rules.forEach(output);
        } else {
            for (ItemBindingRule rule : rules) {
                if (rule.conditions().stream().allMatch(filter)) {
                    output.accept(rule);
                }
            }
        }
    }

    @Nullable
    ItemBindingRule first(Predicate<ItemBindingCondition> filter, Predicate<ItemBindingRule> accept) {
        try {
            this.emit(filter, rule -> {
                if (accept.test(rule)) {
                    throw new FirstRule(rule);
                }
            });
            return null;
        } catch (FirstRule found) {
            return found.rule;
        }
    }

    private static final class FirstRule extends RuntimeException {
        private final ItemBindingRule rule;

        private FirstRule(ItemBindingRule rule) {
            super(null, null, false, false);
            this.rule = rule;
        }
    }

    DeferredItemRules map(@Nullable Predicate<ItemBindingCondition> restriction, UnaryOperator<ItemBindingRule> mapper) {
        return new DeferredItemRules((filter, output) -> {
            Predicate<ItemBindingCondition> allowed = restriction == null ? filter : (filter == null ? restriction : restriction.and(filter));
            this.emit(allowed, rule -> {
                ItemBindingRule mapped = mapper.apply(rule);
                if (mapped != null) {
                    output.accept(mapped);
                }
            });
        });
    }

    void replay(Consumer<ItemBindingRule> output) {
        List<ItemBindingRule> rules = this.resolved;
        if (rules != null) {
            rules.forEach(output);
            return;
        }
        List<ItemBindingRule> collected = new ObjectArrayList<>();
        this.source.emit(null, rule -> {
            collected.add(rule);
            output.accept(rule);
        });
        this.resolved = List.copyOf(collected);
    }

    void prepare(int limit, Consumer<List<ItemBindingRule>> check) {
        if (this.resolved != null) {
            return;
        }
        List<ItemBindingRule> collected = new ObjectArrayList<>();
        this.source.emit(null, new Consumer<>() {
            private long next = (long) limit + 1;

            @Override
            public void accept(ItemBindingRule rule) {
                collected.add(rule);
                if (collected.size() == this.next) {
                    // 按倍增前缀验证，避免反复扫描大量最终归在同一注册变体下的使用阶段。
                    check.accept(collected);
                    this.next *= 2;
                }
            }
        });
        this.resolved = List.copyOf(collected);
    }

    List<ItemBindingRule> list() {
        List<ItemBindingRule> rules = this.resolved;
        if (rules == null) {
            List<ItemBindingRule> collected = new ObjectArrayList<>();
            this.source.emit(null, collected::add);
            rules = List.copyOf(collected);
            this.resolved = rules;
        }
        return rules;
    }

    @Override
    public ItemBindingRule get(int index) {
        return this.list().get(index);
    }

    @Override
    public int size() {
        return this.list().size();
    }

    @Override
    public Iterator<ItemBindingRule> iterator() {
        return this.list().iterator();
    }
}
