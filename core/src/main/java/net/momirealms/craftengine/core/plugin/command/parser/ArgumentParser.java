package net.momirealms.craftengine.core.plugin.command.parser;

import com.mojang.brigadier.arguments.ArgumentType;
import net.momirealms.craftengine.core.plugin.command.CommandContext;
import net.momirealms.craftengine.core.plugin.command.Suggestion;

import java.util.Collection;
import java.util.List;

public interface ArgumentParser<T> {

    T parse(CommandContext<?> context, String input);

    ArgumentType<?> clientType();

    default int findEnd(String input, int start) {
        return tokenEnd(input, start);
    }

    default Collection<Suggestion> suggest(CommandContext<?> context, String input) {
        return List.of();
    }

    default boolean hasClientSuggestions() {
        return false;
    }

    static int tokenEnd(String input, int start) {
        int end = input.indexOf(' ', start);
        return end == -1 ? input.length() : end;
    }
}
