package net.momirealms.craftengine.core.plugin.command;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.plugin.command.parser.ArgumentParser;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class CommandFlags {
    public static final String ARGUMENT_NAME = "flags";
    private final Map<String, Object> values = new HashMap<>();

    public boolean hasFlag(String name) {
        return this.values.containsKey(name);
    }

    public boolean hasFlag(CommandFlag<?> flag) {
        return this.hasFlag(flag.name());
    }

    @SuppressWarnings("unchecked")
    public <T> T getValue(String name, T defaultValue) {
        return (T) this.values.getOrDefault(name, defaultValue);
    }

    // 形如 -s 或 --silent 才是标志，"->" 之类的普通文本不是
    public static boolean isFlag(String input, int start, int end) {
        if (end - start < 2 || input.charAt(start) != '-' || (end - start > 2 && input.charAt(start + 1) != '-')) {
            return false;
        }
        for (int i = start + 1; i < end; i++) {
            char c = input.charAt(i);
            if (!(c >= 'a' && c <= 'z') && !(c >= 'A' && c <= 'Z') && !(c >= '0' && c <= '9') && c != '_' && c != '-') {
                return false;
            }
        }
        return true;
    }

    static boolean startsWithFlag(List<CommandFlag<?>> flags, String input, int start) {
        if (flags.isEmpty() || !input.startsWith("-", start)) {
            return false;
        }
        int end = ArgumentParser.tokenEnd(input, start);
        if (input.startsWith("--", start)) {
            return isFlag(input, start, end);
        }
        String token = input.substring(start, end);
        for (int i = 1; i < token.length(); i++) {
            if (byAlias(flags, token.substring(i, i + 1)) == null) {
                return false;
            }
        }
        return token.length() > 1;
    }

    static int findAfterText(List<CommandFlag<?>> flags, String input, int start) {
        for (int space = input.indexOf(" -", start); space != -1; space = input.indexOf(" -", space + 2)) {
            if (startsWithFlag(flags, input, space + 1)) {
                return space + 1;
            }
        }
        return -1;
    }

    void parse(List<CommandFlag<?>> flags, CommandContext context, String input) {
        int cursor = 0;
        while (cursor < input.length()) {
            if (input.charAt(cursor) == ' ') {
                cursor++;
                continue;
            }
            int end = ArgumentParser.tokenEnd(input, cursor);
            String token = input.substring(cursor, end);
            if (!token.startsWith("-")) {
                throw new CommandParseException("argument.parse.failure.flag.no_flag_started", Component.text(token));
            }
            if (!token.startsWith("--") && token.length() > 2) {
                this.parseCombined(flags, token);
                cursor = end;
                continue;
            }
            CommandFlag<?> flag = byToken(flags, token);
            if (flag == null) {
                throw new CommandParseException("argument.parse.failure.flag.unknown", Component.text(token));
            }
            if (this.values.containsKey(flag.name())) {
                throw new CommandParseException("argument.parse.failure.flag.duplicate_flag", Component.text(token));
            }
            if (flag.parser() == null) {
                this.values.put(flag.name(), Boolean.TRUE);
                cursor = end;
                continue;
            }
            int valueStart = end + 1;
            if (valueStart >= input.length()) {
                throw new CommandParseException("argument.parse.failure.flag.missing_argument", Component.text(flag.name()));
            }
            int valueEnd = flag.parser().findEnd(input, valueStart);
            this.values.put(flag.name(), flag.parser().parse(context, input.substring(valueStart, valueEnd)));
            cursor = valueEnd;
        }
    }

    private void parseCombined(List<CommandFlag<?>> flags, String token) {
        for (int i = 1; i < token.length(); i++) {
            CommandFlag<?> flag = byAlias(flags, token.substring(i, i + 1));
            if (flag == null || flag.parser() != null) {
                throw new CommandParseException("argument.parse.failure.flag.unknown", Component.text(token));
            }
            if (this.values.put(flag.name(), Boolean.TRUE) != null) {
                throw new CommandParseException("argument.parse.failure.flag.duplicate_flag", Component.text(token));
            }
        }
    }

    static List<Suggestion> suggest(List<CommandFlag<?>> flags, CommandContext context, String input) {
        int lastStart = input.lastIndexOf(' ') + 1;
        String current = input.substring(lastStart);
        Set<CommandFlag<?>> used = new HashSet<>();
        CommandFlag<?> pending = null;
        for (String token : input.substring(0, lastStart).split(" ")) {
            if (pending != null) {
                pending = null;
                continue;
            }
            CommandFlag<?> flag = byToken(flags, token);
            if (flag != null) {
                used.add(flag);
                pending = flag.parser() == null ? null : flag;
            } else if (token.startsWith("-") && !token.startsWith("--")) {
                markCombined(flags, token, used);
            }
        }
        if (pending != null) {
            return List.copyOf(pending.parser().suggest(context, current));
        }
        boolean combining = current.length() > 1 && current.startsWith("-") && !current.startsWith("--");
        if (combining) {
            markCombined(flags, current, used);
        }
        List<Suggestion> suggestions = new ArrayList<>();
        for (CommandFlag<?> flag : flags) {
            if (used.contains(flag)) {
                continue;
            }
            suggestions.add(Suggestion.suggestion("--" + flag.name()));
            if (flag.alias() != null) {
                suggestions.add(Suggestion.suggestion((combining ? current : "-") + flag.alias()));
            }
        }
        return suggestions;
    }

    private static void markCombined(List<CommandFlag<?>> flags, String token, Set<CommandFlag<?>> used) {
        for (int i = 1; i < token.length(); i++) {
            CommandFlag<?> flag = byAlias(flags, token.substring(i, i + 1));
            if (flag != null) {
                used.add(flag);
            }
        }
    }

    @Nullable
    private static CommandFlag<?> byToken(List<CommandFlag<?>> flags, String token) {
        if (token.startsWith("--")) {
            for (CommandFlag<?> flag : flags) {
                if (token.regionMatches(true, 2, flag.name(), 0, Math.max(flag.name().length(), token.length() - 2))) {
                    return flag;
                }
            }
            return null;
        }
        return token.startsWith("-") ? byAlias(flags, token.substring(1)) : null;
    }

    @Nullable
    private static CommandFlag<?> byAlias(List<CommandFlag<?>> flags, String alias) {
        for (CommandFlag<?> flag : flags) {
            if (alias.equalsIgnoreCase(flag.alias())) {
                return flag;
            }
        }
        return null;
    }
}
