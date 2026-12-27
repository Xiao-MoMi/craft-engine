package net.momirealms.craftengine.core.plugin.command.parser;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.plugin.command.CommandContext;
import net.momirealms.craftengine.core.plugin.command.CommandParseException;

import java.util.function.Function;

public final class NumberParser<N extends Number & Comparable<N>> implements ArgumentParser<N> {
    private final N min;
    private final N max;
    private final Function<String, N> reader;
    private final ArgumentType<N> clientType;

    private NumberParser(N min, N max, Function<String, N> reader, ArgumentType<N> clientType) {
        this.min = min;
        this.max = max;
        this.reader = reader;
        this.clientType = clientType;
    }

    public static NumberParser<Integer> integerParser() {
        return integerParser(Integer.MIN_VALUE);
    }

    public static NumberParser<Integer> integerParser(int min) {
        return integerParser(min, Integer.MAX_VALUE);
    }

    public static NumberParser<Integer> integerParser(int min, int max) {
        return new NumberParser<>(min, max, Integer::valueOf, IntegerArgumentType.integer(min, max));
    }

    public static NumberParser<Float> floatParser(float min) {
        return floatParser(min, Float.MAX_VALUE);
    }

    public static NumberParser<Float> floatParser(float min, float max) {
        return new NumberParser<>(min, max, Float::valueOf, FloatArgumentType.floatArg(min, max));
    }

    public static NumberParser<Double> doubleParser() {
        return doubleParser(-Double.MAX_VALUE, Double.MAX_VALUE);
    }

    public static NumberParser<Double> doubleParser(double min, double max) {
        return new NumberParser<>(min, max, Double::valueOf, DoubleArgumentType.doubleArg(min, max));
    }

    @Override
    public N parse(CommandContext<?> context, String input) {
        try {
            N value = this.reader.apply(input);
            if (value.compareTo(this.min) >= 0 && value.compareTo(this.max) <= 0) {
                return value;
            }
        } catch (NumberFormatException ignored) {
        }
        throw new CommandParseException("argument.parse.failure.number", Component.text(input), Component.text(this.min.toString()), Component.text(this.max.toString()));
    }

    @Override
    public ArgumentType<?> clientType() {
        return this.clientType;
    }

    @Override
    public boolean hasClientSuggestions() {
        return true;
    }
}
