package net.momirealms.craftengine.bukkit.plugin.command.debug;

import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.bukkit.plugin.command.parser.SelectorParser;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import org.bukkit.entity.Player;

public final class DebugClearCooldownCommand extends BukkitCommandFeature {

    public DebugClearCooldownCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .required("player", SelectorParser.PLAYER)
                .handler(context -> {
                    Player player = context.get("player");
                    BukkitServerPlayer serverPlayer = BukkitAdaptor.adapt(player);
                    if (serverPlayer == null || !serverPlayer.isOnline()) {
                        context.fail(DebugCommandOutput.error("Player '" + player.getName() + "' is unavailable"));
                        return;
                    }
                    serverPlayer.cooldown().clearCooldowns();
                    context.source().sendMessage(DebugCommandOutput.success("Cleared cooldowns for " + serverPlayer.name()));
                });
    }

    @Override
    public String getFeatureID() {
        return "debug_clear_cooldown";
    }
}
