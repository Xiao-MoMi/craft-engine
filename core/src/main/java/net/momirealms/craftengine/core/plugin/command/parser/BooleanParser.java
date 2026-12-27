package net.momirealms.craftengine.core.plugin.command.parser;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.BoolArgumentType;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.plugin.command.CommandContext;
import net.momirealms.craftengine.core.plugin.command.CommandParseException;
import net.momirealms.craftengine.core.plugin.command.Suggestion;

import java.util.Collection;
import java.util.List;

public final class BooleanParser implements ArgumentParser<Boolean> {
    public static final BooleanParser INSTANCE = new BooleanParser();
    private static final List<Suggestion> SUGGESTIONS = List.of(Suggestion.suggestion("true"), Suggestion.suggestion("false"));

    private BooleanParser() {}

    @Override
    public Boolean parse(CommandContext<?> context, String input) {
        if ("true".equalsIgnoreCase(input)) {
            return Boolean.TRUE;
        }
        if ("false".equalsIgnoreCase(input)) {
            return Boolean.FALSE;
        }
        if (input.equals("1")) {
            return Boolean.TRUE;
        }
        if (input.equals("0")) {
            return Boolean.FALSE;
        }
        throw new CommandParseException("argument.parse.failure.boolean", Component.text(input));
    }

    @Override
    public ArgumentType<?> clientType() {
        return BoolArgumentType.bool();
    }

    @Override
    public Collection<Suggestion> suggest(CommandContext<?> context, String input) {
        return SUGGESTIONS;
    }

    @Override
    public boolean hasClientSuggestions() {
        return true;
    }
}
