package net.momirealms.craftengine.core.plugin.command;

import net.momirealms.craftengine.core.plugin.command.parser.ArgumentParser;
import net.momirealms.craftengine.core.util.StringUtils;
import org.jetbrains.annotations.Nullable;

public record CommandFlag<T>(String name, @Nullable String alias, @Nullable ArgumentParser<T> parser, boolean hidden) {

    public CommandFlag {
        if (!StringUtils.isAsciiIdentifier(name) || name.startsWith("-")) {
            throw new IllegalArgumentException("Invalid flag name: " + name);
        }
        if (alias != null && (alias.length() != 1 || !StringUtils.isAsciiIdentifier(alias) || alias.equals("-"))) {
            throw new IllegalArgumentException("Invalid flag alias: " + alias);
        }
    }

    public CommandFlag(String name, @Nullable String alias, @Nullable ArgumentParser<T> parser) {
        this(name, alias, parser, false);
    }

    public static CommandFlag<Void> of(String name) {
        return new CommandFlag<>(name, null, null);
    }

    public static CommandFlag<Void> of(String name, String alias) {
        return new CommandFlag<>(name, alias, null);
    }

    public static CommandFlag<Void> hidden(String name, String alias) {
        return new CommandFlag<>(name, alias, null, true);
    }

    public static <T> CommandFlag<T> of(String name, ArgumentParser<T> parser) {
        return new CommandFlag<>(name, null, parser);
    }
}
