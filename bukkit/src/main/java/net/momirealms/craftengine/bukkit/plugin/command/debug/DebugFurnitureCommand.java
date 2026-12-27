package net.momirealms.craftengine.bukkit.plugin.command.debug;

import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;

public final class DebugFurnitureCommand extends BukkitCommandFeature {

    public DebugFurnitureCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .playerOnly()
                .handler(context -> {
                    BukkitServerPlayer serverPlayer = this.requirePlayer(context);
                    boolean enabled = !serverPlayer.enableFurnitureDebug();
                    serverPlayer.setEnableFurnitureDebug(enabled);
                    context.source().sendMessage(DebugCommandOutput.title("Furniture"));
                    context.source().sendMessage(DebugCommandOutput.status("Debug mode", enabled));
                });
    }

    @Override
    public String getFeatureID() {
        return "debug_furniture";
    }
}
