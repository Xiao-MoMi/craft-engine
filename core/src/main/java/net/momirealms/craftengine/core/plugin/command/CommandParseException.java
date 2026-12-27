package net.momirealms.craftengine.core.plugin.command;

import net.kyori.adventure.text.Component;

public final class CommandParseException extends RuntimeException {
    private final transient Component component;

    public CommandParseException(Component component) {
        super(null, null, false, false);
        this.component = component;
    }

    public CommandParseException(String translationKey, Component... arguments) {
        this(Component.translatable(translationKey, arguments));
    }

    public Component component() {
        return this.component;
    }
}
