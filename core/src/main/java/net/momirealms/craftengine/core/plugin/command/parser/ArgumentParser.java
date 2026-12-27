package net.momirealms.craftengine.core.plugin.command.parser;

import net.momirealms.craftengine.core.plugin.command.CommandContext;
import net.momirealms.craftengine.core.plugin.command.Suggestion;

import java.util.Collection;
import java.util.List;

public interface ArgumentParser<T> {

    T parse(CommandContext context, Object argument);

    default int findEnd(String input, int start) {
        return tokenEnd(input, start);
    }

    default Collection<Suggestion> suggest(CommandContext context, String input) {
        return List.of();
    }

    static int tokenEnd(String input, int start) {
        int end = input.indexOf(' ', start);
        return end == -1 ? input.length() : end;
    }
}
