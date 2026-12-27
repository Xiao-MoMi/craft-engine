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
        insert(this.roots, command, 0);
    }

    private static void insert(Map<String, Node> siblings, Command command, int index) {
        CommandComponent component = command.components().get(index);
        Node existing = siblings.get(component.name());
        if (existing != null && (!component.isLiteral() || !existing.component.isLiteral())) {
            throw conflict(command, existing.owner);
        }
        if (!component.isLiteral()) {
            for (Node sibling : siblings.values()) {
                if (!sibling.component.isLiteral()) {
                    throw conflict(command, sibling.owner);
                }
            }
        }
        Node node = existing == null ? new Node(component, command) : existing;
        boolean last = index + 1 == command.components().size();
        boolean executable = last || command.components().get(index + 1).type() == CommandComponent.Type.OPTIONAL;
        if (executable && node.command != null && node.command != command) {
            throw conflict(command, node.command);
        }
        if (executable && !command.flags().isEmpty()) {
            Node flags = node.child(CommandFlags.ARGUMENT_NAME);
            if (flags != null) {
                throw conflict(command, flags.owner);
            }
        }
        if (!last) {
            if (node.command != null && !node.command.flags().isEmpty() && command.components().get(index + 1).name().equals(CommandFlags.ARGUMENT_NAME)) {
                throw conflict(command, node.command);
            }
            insert(node.children, command, index + 1);
        }
        // 子路径验证成功后再写入，避免注册冲突留下可执行节点或无效的权限分支。
        if (executable) {
            node.command = command;
        }
        node.commands.add(command);
        if (existing == null) {
            siblings.put(component.name(), node);
        }
    }

    private static IllegalStateException conflict(Command command, Command other) {
        return new IllegalStateException("Conflicting commands: '" + command.syntax() + "' and '" + other.syntax() + "'");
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
