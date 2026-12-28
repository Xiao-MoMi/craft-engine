package net.momirealms.craftengine.core.plugin.command;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.plugin.command.parser.ArgumentParser;
import net.momirealms.craftengine.core.util.StringUtils;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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

    static boolean startsWithFlag(List<CommandFlag<?>> flags, String input, int start) {
        if (flags.isEmpty() || !input.startsWith("-", start)) {
            return false;
        }
        int end = ArgumentParser.tokenEnd(input, start);
        if (input.startsWith("--", start)) {
            return end == start + 2 || StringUtils.isAsciiIdentifier(input.substring(start + 2, end));
        }
        for (int i = start + 1; i < end; i++) {
            if (byAlias(flags, input, i) == null) {
                return false;
            }
        }
        return end > start + 1;
    }

    static int findAfterText(List<CommandFlag<?>> flags, String input, int start) {
        for (int space = input.indexOf(" -", start); space != -1; space = input.indexOf(" -", space + 2)) {
            if (startsWithFlag(flags, input, space + 1)) {
                return space + 1;
            }
        }
        return -1;
    }

    static boolean isTextBoundary(String input, int start) {
        return input.startsWith("--", start) && (start + 2 == input.length() || input.charAt(start + 2) == ' ');
    }

    void parse(List<CommandFlag<?>> flags, CommandContext context, String input) {
        this.read(flags, context, input, false);
    }

    static List<Suggestion> suggest(List<CommandFlag<?>> flags, CommandContext context, String input) {
        try {
            return new CommandFlags().read(flags, context, input, true);
        } catch (CommandParseException ignored) {
            return List.of();
        }
    }

    private List<Suggestion> read(List<CommandFlag<?>> flags, CommandContext context, String input, boolean suggesting) {
        int cursor = skipSpaces(input, 0);
        while (cursor < input.length()) {
            int end = ArgumentParser.tokenEnd(input, cursor);
            String token = input.substring(cursor, end);
            // 解析与补全共用已完成的标志和参数，只有光标所在的最后一项交给补全器。
            if (suggesting && end == input.length()) {
                return this.complete(flags, token);
            }
            if (!token.startsWith("-")) {
                throw new CommandParseException("argument.parse.failure.flag.no_flag_started", Component.text(token));
            }
            cursor = skipSpaces(input, end);
            boolean primary = token.startsWith("--");
            if (!primary && token.length() > 2) {
                this.readCombined(flags, token);
                continue;
            }
            CommandFlag<?> flag = primary ? byName(flags, token) : byAlias(flags, token, 1);
            if (flag == null) {
                throw new CommandParseException("argument.parse.failure.flag.unknown", Component.text(token));
            }
            if (this.hasFlag(flag)) {
                throw new CommandParseException("argument.parse.failure.flag.duplicate_flag", Component.text(token));
            }
            ArgumentParser<?> parser = flag.parser();
            if (parser == null) {
                this.values.put(flag.name(), Boolean.TRUE);
                continue;
            }
            if (cursor == input.length() || startsWithFlag(flags, input, cursor)) {
                if (suggesting && cursor == input.length()) {
                    return List.copyOf(parser.suggest(context, ""));
                }
                throw new CommandParseException("argument.parse.failure.flag.missing_argument", Component.text(flag.name()));
            }
            int valueEnd = parser.findEnd(input, cursor);
            String value = input.substring(cursor, valueEnd);
            if (suggesting && valueEnd == input.length()) {
                return List.copyOf(parser.suggest(context, value));
            }
            this.values.put(flag.name(), parser.parse(context, value));
            cursor = skipSpaces(input, valueEnd);
        }
        return suggesting ? this.complete(flags, "") : List.of();
    }

    static int skipSpaces(String input, int cursor) {
        while (cursor < input.length() && input.charAt(cursor) == ' ') {
            cursor++;
        }
        return cursor;
    }

    private void readCombined(List<CommandFlag<?>> flags, String token) {
        for (int i = 1; i < token.length(); i++) {
            CommandFlag<?> flag = byAlias(flags, token, i);
            if (flag == null || flag.parser() != null) {
                throw new CommandParseException("argument.parse.failure.flag.unknown", Component.text(token));
            }
            if (this.values.putIfAbsent(flag.name(), Boolean.TRUE) != null) {
                throw new CommandParseException("argument.parse.failure.flag.duplicate_flag", Component.text(token));
            }
        }
    }

    private List<Suggestion> complete(List<CommandFlag<?>> flags, String current) {
        boolean combining = current.length() > 1 && current.startsWith("-") && !current.startsWith("--");
        if (combining) {
            this.readCombined(flags, current);
        }
        List<Suggestion> suggestions = new ArrayList<>();
        for (CommandFlag<?> flag : flags) {
            if (flag.hidden() || this.hasFlag(flag)) {
                continue;
            }
            if (!combining) {
                String name = "--" + flag.name();
                if (name.regionMatches(true, 0, current, 0, current.length())) {
                    suggestions.add(Suggestion.suggestion(name));
                }
            }
            if (flag.alias() != null && (combining ? flag.parser() == null : (current.isEmpty() || current.equals("-")))) {
                suggestions.add(Suggestion.suggestion((combining ? current : "-") + flag.alias()));
            }
        }
        return suggestions;
    }

    @Nullable
    private static CommandFlag<?> byName(List<CommandFlag<?>> flags, String token) {
        for (CommandFlag<?> flag : flags) {
            if (flag.name().length() == token.length() - 2 && token.regionMatches(true, 2, flag.name(), 0, flag.name().length())) {
                return flag;
            }
        }
        return null;
    }

    @Nullable
    private static CommandFlag<?> byAlias(List<CommandFlag<?>> flags, String input, int index) {
        for (CommandFlag<?> flag : flags) {
            if (flag.alias() != null && input.regionMatches(true, index, flag.alias(), 0, 1)) {
                return flag;
            }
        }
        return null;
    }
}
