package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.momirealms.craftengine.bukkit.plugin.command.ResourceCommand;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.pack.PackEntry;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CommandContext;
import net.momirealms.craftengine.core.plugin.command.CommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.parser.NumberParser;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;

import java.util.ArrayList;
import java.util.List;

public final class ListResourceCommand extends ResourceCommand {
    private static final int PAGE_SIZE = 10;

    public ListResourceCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder.optional("page", NumberParser.integerParser(1)).handler(this::list);
    }

    private void list(CommandContext context) {
        List<PackEntry> entries = this.plugin().packManager().registry().entries();
        int pages = Math.max(1, Math.ceilDiv(entries.size(), PAGE_SIZE));
        int page = context.getOrDefault("page", 1);
        if (page > pages) {
            this.handleFailure(context, MessageConstants.COMMAND_RESOURCE_PAGE_INVALID, Component.text(pages));
            return;
        }
        CommandSourceStack source = context.source();
        int start = (page - 1) * PAGE_SIZE;
        List<Component> rows = new ArrayList<>(PAGE_SIZE);
        for (int i = start; i < Math.min(start + PAGE_SIZE, entries.size()); i++) {
            PackEntry entry = entries.get(i);
            Pack pack = entry.pack();
            Component label = pack == null ? Component.text(entry.id()) : withVersion(this.infoLink(source, entry.id()), pack.meta().version());
            Component detail = pack == null ? this.path(entry.path()) : this.origin(source, entry);
            rows.add(this.translated(source, "list.row", label, this.status(source, entry), detail));
        }
        TextComponent.Builder index = Component.text();
        if (page > 1) {
            index.append(this.link(source, this.getFeatureID(), Integer.toString(page - 1), Component.text("◀ ")));
        }
        index.append(Component.text(page + "/" + pages, NamedTextColor.GRAY));
        if (page < pages) {
            index.append(this.link(source, this.getFeatureID(), Integer.toString(page + 1), Component.text(" ▶")));
        }
        this.handleFeedback(context, MessageConstants.COMMAND_RESOURCE_PAGE, Component.text(entries.size()), index.build(), Component.join(JoinConfiguration.newlines(), rows));
    }

    @Override
    public String getFeatureID() {
        return "list_resource";
    }
}
