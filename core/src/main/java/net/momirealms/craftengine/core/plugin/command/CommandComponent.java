package net.momirealms.craftengine.core.plugin.command;

import net.momirealms.craftengine.core.plugin.command.parser.ArgumentParser;
import org.jetbrains.annotations.Nullable;

public record CommandComponent(String name, Type type, @Nullable ArgumentParser<?> parser, @Nullable SuggestionProvider suggestions) {

    public boolean isLiteral() {
        return this.type == Type.LITERAL;
    }

    public enum Type {
        LITERAL,
        REQUIRED,
        OPTIONAL
    }
}
