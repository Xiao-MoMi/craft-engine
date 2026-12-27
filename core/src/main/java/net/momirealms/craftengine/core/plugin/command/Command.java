package net.momirealms.craftengine.core.plugin.command;

import net.momirealms.craftengine.core.plugin.command.parser.ArgumentParser;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

public final class Command<C> {
    private final List<CommandComponent<C>> components;
    private final List<CommandFlag<?>> flags;
    private final Class<?> senderType;
    private final String permission;
    private final Consumer<CommandContext<C>> handler;

    private Command(Builder<C> builder) {
        this.components = List.copyOf(builder.components);
        this.flags = List.copyOf(builder.flags);
        this.senderType = builder.senderType;
        this.permission = builder.permission;
        this.handler = Objects.requireNonNull(builder.handler, "handler");
    }

    public static <C> Builder<C> builder(String root) {
        return new Builder<C>().literal(root);
    }

    public List<CommandComponent<C>> components() {
        return this.components;
    }

    public List<CommandFlag<?>> flags() {
        return this.flags;
    }

    public Class<?> senderType() {
        return this.senderType;
    }

    @Nullable
    public String permission() {
        return this.permission;
    }

    public Consumer<CommandContext<C>> handler() {
        return this.handler;
    }

    public String syntax() {
        StringBuilder builder = new StringBuilder();
        for (CommandComponent<C> component : this.components) {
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

    public static final class Builder<C> {
        private final List<CommandComponent<C>> components = new ArrayList<>();
        private final List<CommandFlag<?>> flags = new ArrayList<>();
        private Class<?> senderType = Object.class;
        private String permission;
        private Consumer<CommandContext<C>> handler;

        private Builder() {}

        public Builder<C> literal(String name) {
            return this.component(name, CommandComponent.Type.LITERAL, null, null);
        }

        public Builder<C> required(String name, ArgumentParser<?> parser) {
            return this.component(name, CommandComponent.Type.REQUIRED, parser, null);
        }

        public Builder<C> required(String name, ArgumentParser<?> parser, SuggestionProvider<C> suggestions) {
            return this.component(name, CommandComponent.Type.REQUIRED, parser, suggestions);
        }

        public Builder<C> optional(String name, ArgumentParser<?> parser) {
            return this.component(name, CommandComponent.Type.OPTIONAL, parser, null);
        }

        public Builder<C> optional(String name, ArgumentParser<?> parser, SuggestionProvider<C> suggestions) {
            return this.component(name, CommandComponent.Type.OPTIONAL, parser, suggestions);
        }

        private Builder<C> component(String name, CommandComponent.Type type, ArgumentParser<?> parser, SuggestionProvider<C> suggestions) {
            this.components.add(new CommandComponent<>(name, type, parser, suggestions));
            return this;
        }

        public Builder<C> flag(CommandFlag<?> flag) {
            this.flags.add(flag);
            return this;
        }

        public Builder<C> permission(@Nullable String permission) {
            this.permission = permission == null || permission.isEmpty() ? null : permission;
            return this;
        }

        @SuppressWarnings("unchecked")
        public <N extends C> Builder<N> senderType(Class<N> senderType) {
            this.senderType = senderType;
            return (Builder<N>) this;
        }

        public Builder<C> handler(Consumer<CommandContext<C>> handler) {
            this.handler = handler;
            return this;
        }

        public Command<C> build() {
            return new Command<>(this);
        }
    }
}
