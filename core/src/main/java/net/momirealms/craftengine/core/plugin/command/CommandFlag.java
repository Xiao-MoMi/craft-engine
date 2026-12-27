package net.momirealms.craftengine.core.plugin.command;

import net.momirealms.craftengine.core.plugin.command.parser.ArgumentParser;
import org.jetbrains.annotations.Nullable;

public record CommandFlag<T>(String name, @Nullable String alias, @Nullable ArgumentParser<T> parser) {

    public static CommandFlag<Void> of(String name) {
        return new CommandFlag<>(name, null, null);
    }

    public static CommandFlag<Void> of(String name, String alias) {
        return new CommandFlag<>(name, alias, null);
    }

    public static <T> CommandFlag<T> of(String name, ArgumentParser<T> parser) {
        return new CommandFlag<>(name, null, parser);
    }
}
