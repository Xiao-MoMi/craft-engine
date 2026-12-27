package net.momirealms.craftengine.bukkit.plugin.command.debug;

import net.momirealms.craftengine.bukkit.plugin.command.feature.PlayerTargetCommand;
import net.momirealms.craftengine.bukkit.plugin.command.parser.SelectorParser;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import org.bukkit.entity.Player;

public final class DebugClearCooldownCommand extends PlayerTargetCommand {

    public DebugClearCooldownCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .required("player", SelectorParser.PLAYER)
                .handler(context -> {
                    Player player = context.get("player");
                    this.runForPlayer(context, player, serverPlayer -> {
                        serverPlayer.cooldown().clearCooldowns();
                        return Outcome.success(DebugCommandOutput.success("Cleared cooldowns for " + serverPlayer.name()));
                    });
                });
    }

    @Override
    public String getFeatureID() {
        return "debug_clear_cooldown";
    }
}
