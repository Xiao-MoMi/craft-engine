package net.momirealms.craftengine.core.plugin.command;

import net.momirealms.craftengine.core.plugin.command.parser.ArgumentParser;
import net.momirealms.craftengine.core.plugin.command.parser.StringParser;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

public final class Command {
    private final List<CommandComponent> components;
    private final Map<String, CommandComponent> arguments;
    private final List<CommandFlag<?>> flags;
    private final boolean playerOnly;
    private final String permission;
    private final Consumer<CommandContext> handler;

    private Command(Builder builder) {
        this.components = List.copyOf(builder.components);
        this.arguments = indexArguments(this.components);
        this.flags = List.copyOf(builder.flags);
        this.playerOnly = builder.playerOnly;
        this.permission = builder.permission;
        this.handler = Objects.requireNonNull(builder.handler, "handler");
    }

    public static Builder builder(String root) {
        return new Builder().literal(root);
    }

    public List<CommandComponent> components() {
        return this.components;
    }

    CommandComponent argument(String name) {
        CommandComponent argument = this.arguments.get(name);
        if (argument == null) {
            throw new IllegalArgumentException("No argument named '" + name + "' in this command");
        }
        return argument;
    }

    private static Map<String, CommandComponent> indexArguments(List<CommandComponent> components) {
        Map<String, CommandComponent> arguments = new HashMap<>();
        boolean optional = false;
        for (int i = 0; i < components.size(); i++) {
            CommandComponent component = components.get(i);
            String name = component.name();
            if (name.isEmpty() || name.chars().anyMatch(Character::isWhitespace)) {
                throw new IllegalArgumentException("Invalid command component name: '" + name + "'");
            }
            if (component.type() == CommandComponent.Type.OPTIONAL) {
                optional = true;
            } else if (optional) {
                throw new IllegalArgumentException("Required component '" + name + "' cannot follow an optional argument");
            }
            if (component.isLiteral()) {
                continue;
            }
            if (CommandFlags.ARGUMENT_NAME.equals(name) || arguments.putIfAbsent(name, component) != null) {
                throw new IllegalArgumentException("Reserved or duplicate argument name: " + name);
            }
            ArgumentParser<?> parser = Objects.requireNonNull(component.parser(), "parser");
            if ((parser == StringParser.GREEDY || parser == StringParser.GREEDY_FLAG_YIELDING) && i + 1 < components.size()) {
                throw new IllegalArgumentException("Greedy argument '" + name + "' must be last");
            }
        }
        return Map.copyOf(arguments);
    }

    public List<CommandFlag<?>> flags() {
        return this.flags;
    }

    public boolean playerOnly() {
        return this.playerOnly;
    }

    @Nullable
    public String permission() {
        return this.permission;
    }

    public Consumer<CommandContext> handler() {
        return this.handler;
    }

    public String syntax() {
        StringBuilder builder = new StringBuilder();
        for (CommandComponent component : this.components) {
            if (!builder.isEmpty()) {
                builder.append(' ');
            }
            switch (component.type()) {
                case LITERAL -> builder.append(component.name());
                case REQUIRED -> builder.append('<').append(component.name()).append('>');
                case OPTIONAL -> builder.append('[').append(component.name()).append(']');
            }
        }
        boolean hasFlags = false;
        for (CommandFlag<?> flag : this.flags) {
            if (flag.hidden()) {
                continue;
            }
            builder.append(hasFlags ? " | --" : " [--").append(flag.name());
            hasFlags = true;
            if (flag.parser() != null) {
                builder.append(" [").append(flag.name()).append(']');
            }
        }
        if (hasFlags) {
            builder.append(']');
        }
        return builder.toString();
    }

    public static final class Builder {
        private final List<CommandComponent> components = new ArrayList<>();
        private final List<CommandFlag<?>> flags = new ArrayList<>();
        private boolean playerOnly;
        private String permission;
        private Consumer<CommandContext> handler;

        private Builder() {}

        public Builder literal(String name) {
            return this.component(name, CommandComponent.Type.LITERAL, null, null);
        }

        public Builder required(String name, ArgumentParser<?> parser) {
            return this.component(name, CommandComponent.Type.REQUIRED, parser, null);
        }

        public Builder required(String name, ArgumentParser<?> parser, SuggestionProvider suggestions) {
            return this.component(name, CommandComponent.Type.REQUIRED, parser, suggestions);
        }

        public Builder optional(String name, ArgumentParser<?> parser) {
            return this.component(name, CommandComponent.Type.OPTIONAL, parser, null);
        }

        public Builder optional(String name, ArgumentParser<?> parser, SuggestionProvider suggestions) {
            return this.component(name, CommandComponent.Type.OPTIONAL, parser, suggestions);
        }

        private Builder component(String name, CommandComponent.Type type, ArgumentParser<?> parser, SuggestionProvider suggestions) {
            this.components.add(new CommandComponent(name, type, parser, suggestions));
            return this;
        }

        public Builder flag(CommandFlag<?> flag) {
            for (CommandFlag<?> existing : this.flags) {
                if (flag.name().equalsIgnoreCase(existing.name())) {
                    throw new IllegalArgumentException("Duplicate flag name: " + flag.name());
                }
                if (flag.alias() != null && flag.alias().equalsIgnoreCase(existing.alias())) {
                    throw new IllegalArgumentException("Duplicate flag alias: " + flag.alias());
                }
            }
            this.flags.add(flag);
            return this;
        }

        public Builder permission(@Nullable String permission) {
            this.permission = permission == null || permission.isEmpty() ? null : permission;
            return this;
        }

        public Builder playerOnly() {
            this.playerOnly = true;
            return this;
        }

        public Builder handler(Consumer<CommandContext> handler) {
            this.handler = handler;
            return this;
        }

        public Command build() {
            return new Command(this);
        }
    }
}
