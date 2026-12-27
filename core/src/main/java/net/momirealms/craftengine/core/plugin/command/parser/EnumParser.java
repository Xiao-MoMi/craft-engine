package net.momirealms.craftengine.core.plugin.command.parser;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.plugin.command.CommandContext;
import net.momirealms.craftengine.core.plugin.command.CommandParseException;
import net.momirealms.craftengine.core.plugin.command.Suggestion;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

public final class EnumParser<E extends Enum<E>> implements ArgumentParser<E> {
    private final E[] values;
    private final List<Suggestion> suggestions;

    private EnumParser(Class<E> enumClass) {
        this.values = enumClass.getEnumConstants();
        this.suggestions = Arrays.stream(this.values).map(value -> Suggestion.suggestion(value.name().toLowerCase(Locale.ROOT))).toList();
    }

    public static <E extends Enum<E>> EnumParser<E> enumParser(Class<E> enumClass) {
        return new EnumParser<>(enumClass);
    }

    @Override
    public E parse(CommandContext context, Object argument) {
        String input = (String) argument;
        for (E value : this.values) {
            if (value.name().equalsIgnoreCase(input)) {
                return value;
            }
        }
        String accepted = this.suggestions.stream().map(Suggestion::text).collect(Collectors.joining(", "));
        throw new CommandParseException("argument.parse.failure.enum", Component.text(input), Component.text(accepted));
    }

    @Override
    public Collection<Suggestion> suggest(CommandContext context, String input) {
        return this.suggestions;
    }
}
