package net.momirealms.craftengine.core.plugin.command;

import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

public final class CommandContext {
    private final CommandSourceStack source;
    private final Command command;
    private final Map<String, String> arguments;
    private final Map<String, Object> values = new HashMap<>();
    private final CommandFlags flags = new CommandFlags();

    CommandContext(CommandSourceStack source, Command command, Map<String, String> arguments) {
        this.source = source;
        this.command = command;
        this.arguments = arguments;
    }

    public CommandSourceStack source() {
        return this.source;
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
        for (CommandComponent component : this.command.components()) {
            if (!component.isLiteral() && this.contains(component.name())) {
                this.get(component.name());
            }
        }
        String flagInput = this.flagInput();
        if (flagInput != null) {
            this.flags.parse(this.command.flags(), this, flagInput);
        }
    }

    @Nullable
    String flagInput() {
        return this.arguments.get(CommandFlags.ARGUMENT_NAME);
    }

    private Object parse(String name) {
        String input = this.arguments.get(name);
        if (input != null) {
            return this.command.argument(name).parser().parse(this, input);
        }
        throw new IllegalArgumentException("No argument named '" + name + "' in this command");
    }
}
