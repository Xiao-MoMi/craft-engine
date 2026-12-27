package net.momirealms.craftengine.core.plugin.command.parser;

import net.momirealms.craftengine.core.plugin.command.CommandContext;
import net.momirealms.craftengine.core.plugin.command.CommandFlags;

public enum StringParser implements ArgumentParser<String> {
    SINGLE,
    GREEDY,
    GREEDY_FLAG_YIELDING;

    @Override
    public String parse(CommandContext context, String input) {
        return input;
    }

    @Override
    public int findEnd(String input, int start) {
        if (this == SINGLE) {
            return ArgumentParser.tokenEnd(input, start);
        }
        if (this == GREEDY) {
            return input.length();
        }
        int cursor = start;
        while (cursor < input.length()) {
            int end = ArgumentParser.tokenEnd(input, cursor);
            if (CommandFlags.isFlag(input, cursor, end)) {
                return Math.max(start, cursor - 1);
            }
            cursor = end + 1;
        }
        return input.length();
    }
}
