package net.momirealms.craftengine.core.plugin.command.parser;

import net.momirealms.craftengine.core.plugin.command.CommandContext;

public enum StringParser implements ArgumentParser<String> {
    SINGLE,
    QUOTED,
    GREEDY,
    GREEDY_FLAG_YIELDING;

    @Override
    public String parse(CommandContext context, Object argument) {
        return (String) argument;
    }

    @Override
    public int findEnd(String input, int start) {
        return switch (this) {
            case SINGLE, QUOTED -> ArgumentParser.tokenEnd(input, start);
            case GREEDY, GREEDY_FLAG_YIELDING -> input.length();
        };
    }
}
