package net.momirealms.craftengine.core.plugin.command;

import com.mojang.brigadier.context.StringRange;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

public final class CommandContext {
    private final CommandSourceStack source;
    private final Command command;
    private final String input;
    private final Map<String, Argument> arguments = new HashMap<>();
    private final CommandFlags flags = new CommandFlags();
    private String flagInput;
    private Failure failure;

    CommandContext(CommandSourceStack source, Command command, String input) {
        this.source = source;
        this.command = command;
        this.input = input;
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

    public String rawInput(String name) {
        return this.argument(name).range.get(this.input);
    }

    @SuppressWarnings("unchecked")
    public <T> T get(String name) {
        Argument argument = this.argument(name);
        if (!argument.resolved) {
            argument.value = this.command.argument(name).parser().parse(this, argument.value);
            argument.resolved = true;
        }
        return (T) argument.value;
    }

    public <T> T getOrDefault(String name, @Nullable T defaultValue) {
        return this.contains(name) ? this.get(name) : defaultValue;
    }

    public void fail() {
        this.failure = Failure.SILENT;
    }

    public void fail(Component message) {
        this.failure = this.flags.hasFlag(FlagKeys.SILENT) || message == Component.empty() ? Failure.SILENT : new Failure(message);
    }

    @Nullable
    Failure failure() {
        return this.failure;
    }

    record Failure(@Nullable Component message) {
        private static final Failure SILENT = new Failure(null);
    }

    void put(String name, StringRange range, Object value) {
        this.arguments.put(name, new Argument(range, value));
    }

    void parseAll() {
        for (CommandComponent component : this.command.components()) {
            if (!component.isLiteral() && this.contains(component.name())) {
                this.get(component.name());
            }
        }
        if (this.flagInput != null) {
            this.flags.parse(this.command.flags(), this, this.flagInput);
        }
    }

    @Nullable
    String flagInput() {
        return this.flagInput;
    }

    void setFlagInput(String input) {
        this.flagInput = input;
    }

    private Argument argument(String name) {
        Argument argument = this.arguments.get(name);
        if (argument == null) {
            throw new IllegalArgumentException("No argument named '" + name + "' in this command");
        }
        return argument;
    }

    private static final class Argument {
        private final StringRange range;
        private Object value;
        private boolean resolved;

        private Argument(StringRange range, Object value) {
            this.range = range;
            this.value = value;
        }
    }
}
