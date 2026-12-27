package net.momirealms.craftengine.bukkit.plugin.command.debug;

import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;

public final class DebugItemIdCommand extends BukkitCommandFeature {

    public DebugItemIdCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .playerOnly()
                .handler(context -> {
                    BukkitServerPlayer player = this.requirePlayer(context);

                    Item item = player.getItemInHand(InteractionHand.MAIN_HAND);
                    CommandSourceStack source = context.source();
                    if (item.isEmpty()) {
                        source.sendMessage(DebugCommandOutput.error("The main hand is empty"));
                        return;
                    }

                    source.sendMessage(DebugCommandOutput.title("Item ID"));
                    source.sendMessage(DebugCommandOutput.value("ID", item.id()));
                });
    }

    @Override
    public String getFeatureID() {
        return "debug_item_id";
    }
}
