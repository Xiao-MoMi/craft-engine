package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.momirealms.craftengine.bukkit.plugin.command.parser.SelectorParser;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.FlagKeys;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import org.bukkit.entity.Player;

import java.util.Collection;

public final class SendResourcePackCommand extends PlayerTargetCommand {

    public SendResourcePackCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .flag(FlagKeys.SILENT_FLAG)
                .required("player", SelectorParser.PLAYERS)
                .handler(context -> {
                    Collection<Player> players = context.get("player");
                    this.applyToPlayers(context, players, player -> this.plugin().packManager().sendPreparedResourcePacks(player)
                            .thenApply(sent -> sent ? Outcome.SUCCESS : Outcome.SKIPPED), target -> {
                        this.handleFeedback(context, players.size() == 1 ? MessageConstants.COMMAND_SEND_RESOURCE_PACK_SUCCESS_SINGLE : MessageConstants.COMMAND_SEND_RESOURCE_PACK_SUCCESS_MULTIPLE, target);
                    });
                });
    }

    @Override
    public String getFeatureID() {
        return "send_resource_pack";
    }
}
