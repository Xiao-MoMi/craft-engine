package net.momirealms.craftengine.core.plugin.command;

import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

public final class CommandContext<C> {
    private final C sender;
    private final Command<C> command;
    private final Map<String, String> arguments;
    private final Map<String, Object> values = new HashMap<>();
    private final CommandFlags flags = new CommandFlags();

    CommandContext(C sender, Command<C> command, Map<String, String> arguments) {
        this.sender = sender;
        this.command = command;
        this.arguments = arguments;
    }

    public C sender() {
        return this.sender;
    }

    public CommandFlags flags() {
        return this.flags;
    }

    public boolean contains(String name) {
        return this.arguments.containsKey(name);
    }

    @SuppressWarnings("unchecked")
    public <T> T get(String name) {
        Object value = this.values.get(name);
        if (value == null) {
            value = this.parse(name);
            this.values.put(name, value);
        }
        return (T) value;
    }

    public <T> T getOrDefault(String name, @Nullable T defaultValue) {
        return this.contains(name) ? this.get(name) : defaultValue;
    }

    void parseAll() {
        for (CommandComponent<C> component : this.command.components()) {
            if (!component.isLiteral() && this.contains(component.name())) {
                this.get(component.name());
            }
        }
        String flagInput = this.arguments.get(CommandFlags.ARGUMENT_NAME);
        if (flagInput != null) {
            this.flags.parse(this.command.flags(), this, flagInput);
        }
    }

    private Object parse(String name) {
        String input = this.arguments.get(name);
        if (input != null) {
            for (CommandComponent<C> component : this.command.components()) {
                if (!component.isLiteral() && component.name().equals(name)) {
                    return component.parser().parse(this, input);
                }
            }
        }
        throw new IllegalArgumentException("No argument named '" + name + "' in this command");
    }
}
