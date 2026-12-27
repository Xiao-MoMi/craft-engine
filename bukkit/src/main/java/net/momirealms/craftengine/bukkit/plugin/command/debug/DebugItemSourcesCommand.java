package net.momirealms.craftengine.bukkit.plugin.command.debug;

import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.compatibility.ItemSource;

import java.util.List;

public final class DebugItemSourcesCommand extends BukkitCommandFeature {

    public DebugItemSourcesCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder.handler(context -> {
            CommandSourceStack source = context.source();
            List<ItemSource> itemSources = plugin().compatibilityManager().itemSources();
            source.sendMessage(DebugCommandOutput.title("Item Sources"));
            source.sendMessage(DebugCommandOutput.value("Count", itemSources.size()));
            source.sendMessage(DebugCommandOutput.section("Effective order"));
            if (itemSources.isEmpty()) {
                source.sendMessage(DebugCommandOutput.empty(2));
                return;
            }
            for (ItemSource itemSource : itemSources) {
                source.sendMessage(DebugCommandOutput.listItem(2, itemSource.plugin()));
            }
        });
    }

    @Override
    public String getFeatureID() {
        return "debug_item_sources";
    }
}
