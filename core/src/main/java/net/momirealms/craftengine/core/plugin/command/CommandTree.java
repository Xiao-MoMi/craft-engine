package net.momirealms.craftengine.core.plugin.command;

import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

public final class CommandTree {
    private final Map<String, Node> roots = new LinkedHashMap<>();

    public Collection<Node> roots() {
        return this.roots.values();
    }

    @Nullable
    public Node root(String name) {
        return this.roots.get(name);
    }

    public void clear() {
        this.roots.clear();
    }

    void insert(Command command) {
        Node node = null;
        for (CommandComponent component : command.components()) {
            if (component.type() == CommandComponent.Type.OPTIONAL) {
                node.setCommand(command);
            }
            Map<String, Node> siblings = node == null ? this.roots : node.children;
            Node next = siblings.get(component.name());
            if (next == null) {
                next = new Node(component, command);
                siblings.put(component.name(), next);
            } else if (!component.isLiteral() || !next.component.isLiteral()) {
                throw new IllegalStateException("Conflicting commands: '" + command.syntax() + "' and '" + next.owner.syntax() + "'");
            }
            next.commands.add(command);
            node = next;
        }
        node.setCommand(command);
    }

    public static final class Node {
        private final CommandComponent component;
        private final Command owner;
        private final Map<String, Node> children = new TreeMap<>();
        private final Set<Command> commands = new HashSet<>();
        private Command command;

        private Node(CommandComponent component, Command owner) {
            this.component = component;
            this.owner = owner;
        }

        private void setCommand(Command command) {
            if (this.command != null && this.command != command) {
                throw new IllegalStateException("Conflicting commands: '" + command.syntax() + "' and '" + this.command.syntax() + "'");
            }
            this.command = command;
        }

        public CommandComponent component() {
            return this.component;
        }

        public Command owner() {
            return this.owner;
        }

        public Collection<Node> children() {
            return this.children.values();
        }

        @Nullable
        public Node child(String name) {
            return this.children.get(name);
        }

        public Set<Command> commands() {
            return this.commands;
        }

        @Nullable
        public Command command() {
            return this.command;
        }
    }
}
