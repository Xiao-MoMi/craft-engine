package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.format.NamedTextColor;
import net.momirealms.craftengine.bukkit.plugin.command.ResourceCommand;
import net.momirealms.craftengine.core.pack.PackEntry;
import net.momirealms.craftengine.core.pack.PackRegistry;
import net.momirealms.craftengine.core.pack.PackStatus;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CommandContext;
import net.momirealms.craftengine.core.plugin.command.CommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class TreeResourceCommand extends ResourceCommand {
    private static final int MAX_ROWS = 50;

    public TreeResourceCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return this.packArgument(builder).handler(this::tree);
    }

    private void tree(CommandContext context) {
        String id = context.get("pack");
        PackRegistry registry = this.plugin().packManager().registry();
        PackEntry entry = registry.entry(id);
        if (entry == null) {
            this.handleFailure(context, MessageConstants.COMMAND_RESOURCE_UNKNOWN, Component.text(id));
            return;
        }
        Tree tree = new Tree(context.source(), registry);
        tree.append(entry, "  ", "  ");
        this.handleFeedback(context, MessageConstants.COMMAND_RESOURCE_TREE, Component.join(JoinConfiguration.newlines(), tree.rows));
    }

    private final class Tree {
        private final CommandSourceStack source;
        private final PackRegistry registry;
        private final Set<String> expanded = new HashSet<>();
        private final List<Component> rows = new ArrayList<>();

        private Tree(CommandSourceStack source, PackRegistry registry) {
            this.source = source;
            this.registry = registry;
        }

        private void append(PackEntry entry, String label, String indent) {
            if (this.rows.size() == MAX_ROWS) {
                this.rows.add(TreeResourceCommand.this.translated(this.source, "tree.truncated"));
                return;
            }
            boolean first = this.expanded.add(entry.id());
            Component line = Component.empty().append(Component.text(label, NamedTextColor.DARK_GRAY)).append(TreeResourceCommand.this.infoLink(this.source, entry.id()));
            if (entry.status() != PackStatus.ENABLED) {
                line = line.append(Component.space()).append(TreeResourceCommand.this.status(this.source, entry));
            }
            if (!first) {
                this.rows.add(line.append(Component.text(" ↩", NamedTextColor.GRAY)));
                return;
            }
            this.rows.add(line);
            List<String> dependents = this.registry.dependents(entry.id());
            for (int i = 0; i < dependents.size() && this.rows.size() <= MAX_ROWS; i++) {
                PackEntry dependent = this.registry.entry(dependents.get(i));
                if (dependent != null) {
                    boolean last = i == dependents.size() - 1;
                    this.append(dependent, indent + (last ? "└── " : "├── "), indent + (last ? "    " : "│   "));
                }
            }
        }
    }

    @Override
    public String getFeatureID() {
        return "tree_resource";
    }
}
