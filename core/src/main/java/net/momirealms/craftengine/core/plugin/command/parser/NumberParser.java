package net.momirealms.craftengine.core.plugin.command.parser;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.plugin.command.CommandContext;
import net.momirealms.craftengine.core.plugin.command.CommandParseException;

import java.util.function.Function;

public final class NumberParser<N extends Number & Comparable<N>> implements ArgumentParser<N> {
    private final N min;
    private final N max;
    private final Function<String, N> reader;

    private NumberParser(N min, N max, Function<String, N> reader) {
        this.min = min;
        this.max = max;
        this.reader = reader;
    }

    public static NumberParser<Integer> integerParser() {
        return integerParser(Integer.MIN_VALUE);
    }

    public static NumberParser<Integer> integerParser(int min) {
        return integerParser(min, Integer.MAX_VALUE);
    }

    public static NumberParser<Integer> integerParser(int min, int max) {
        return new NumberParser<>(min, max, Integer::valueOf);
    }

    public static NumberParser<Float> floatParser(float min) {
        return floatParser(min, Float.MAX_VALUE);
    }

    public static NumberParser<Float> floatParser(float min, float max) {
        return new NumberParser<>(min, max, Float::valueOf);
    }

    public static NumberParser<Double> doubleParser() {
        return doubleParser(-Double.MAX_VALUE, Double.MAX_VALUE);
    }

    public static NumberParser<Double> doubleParser(double min, double max) {
        return new NumberParser<>(min, max, Double::valueOf);
    }

    public N min() {
        return this.min;
    }

    public N max() {
        return this.max;
    }

    @SuppressWarnings("unchecked")
    @Override
    public N parse(CommandContext context, Object argument) {
        if (this.min.getClass().isInstance(argument)) {
            return (N) argument;
        }
        String input = (String) argument;
        try {
            N value = this.reader.apply(input);
            if (value.compareTo(this.min) >= 0 && value.compareTo(this.max) <= 0) {
                return value;
            }
        } catch (NumberFormatException ignored) {
        }
        throw new CommandParseException("argument.parse.failure.number", Component.text(input), Component.text(this.min.toString()), Component.text(this.max.toString()));
    }
}
