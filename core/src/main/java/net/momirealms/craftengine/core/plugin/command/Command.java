package net.momirealms.craftengine.core.plugin.command;

import net.momirealms.craftengine.core.plugin.command.parser.ArgumentParser;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

public final class Command {
    private final List<CommandComponent> components;
    private final List<CommandFlag<?>> flags;
    private final boolean playerOnly;
    private final String permission;
    private final Consumer<CommandContext> handler;

    private Command(Builder builder) {
        this.components = List.copyOf(builder.components);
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
        for (CommandComponent component : this.components) {
            if (!component.isLiteral() && component.name().equals(name)) {
                return component;
            }
        }
        throw new IllegalArgumentException("No argument named '" + name + "' in this command");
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
        if (this.flags.isEmpty()) {
            return builder.toString();
        }
        builder.append(" [");
        for (int i = 0; i < this.flags.size(); i++) {
            CommandFlag<?> flag = this.flags.get(i);
            builder.append(i == 0 ? "--" : " | --").append(flag.name());
            if (flag.parser() != null) {
                builder.append(" [").append(flag.name()).append(']');
            }
        }
        return builder.append(']').toString();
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
