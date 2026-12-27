package net.momirealms.craftengine.core.plugin.command;

import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

public final class CommandTree<C> {
    private final Map<String, Node<C>> roots = new LinkedHashMap<>();

    public Collection<Node<C>> roots() {
        return this.roots.values();
    }

    @Nullable
    public Node<C> root(String name) {
        return this.roots.get(name);
    }

    public void clear() {
        this.roots.clear();
    }

    void insert(Command<C> command) {
        Node<C> node = null;
        for (CommandComponent<C> component : command.components()) {
            if (component.type() == CommandComponent.Type.OPTIONAL) {
                node.setCommand(command);
            }
            Map<String, Node<C>> siblings = node == null ? this.roots : node.children;
            Node<C> next = siblings.get(component.name());
            if (next == null) {
                next = new Node<>(component, command);
                siblings.put(component.name(), next);
            } else if (!component.isLiteral() || !next.component.isLiteral()) {
                throw new IllegalStateException("Conflicting commands: '" + command.syntax() + "' and '" + next.owner.syntax() + "'");
            }
            next.commands.add(command);
            node = next;
        }
        node.setCommand(command);
    }

    public static final class Node<C> {
        private final CommandComponent<C> component;
        private final Command<C> owner;
        private final Map<String, Node<C>> children = new TreeMap<>();
        private final Set<Command<C>> commands = new HashSet<>();
        private Command<C> command;

        private Node(CommandComponent<C> component, Command<C> owner) {
            this.component = component;
            this.owner = owner;
        }

        private void setCommand(Command<C> command) {
            if (this.command != null && this.command != command) {
                throw new IllegalStateException("Conflicting commands: '" + command.syntax() + "' and '" + this.command.syntax() + "'");
            }
            this.command = command;
        }

        public CommandComponent<C> component() {
            return this.component;
        }

        public Command<C> owner() {
            return this.owner;
        }

        public Collection<Node<C>> children() {
            return this.children.values();
        }

        @Nullable
        public Node<C> child(String name) {
            return this.children.get(name);
        }

        public Set<Command<C>> commands() {
            return this.commands;
        }

        @Nullable
        public Command<C> command() {
            return this.command;
        }
    }
}
