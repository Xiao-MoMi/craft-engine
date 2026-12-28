package net.momirealms.craftengine.core.plugin.command;

import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public record Suggestion(@NotNull String text, @Nullable Component tooltip) {

    public static Suggestion suggestion(@NotNull String text) {
        return new Suggestion(text, null);
    }

    public static Suggestion suggestion(@NotNull String text, @Nullable Component tooltip) {
        return new Suggestion(text, tooltip);
    }
}
