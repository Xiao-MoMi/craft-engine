package net.momirealms.craftengine.bukkit.plugin.command.debug;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.FlagKeys;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.incendo.cloud.Command;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.bukkit.data.SinglePlayerSelector;
import org.incendo.cloud.bukkit.parser.selector.SinglePlayerSelectorParser;
import org.incendo.cloud.parser.standard.EnumParser;

public final class DebugItemModelObfuscationCommand extends BukkitCommandFeature<CommandSender> {

    public DebugItemModelObfuscationCommand(CraftEngineCommandManager<CommandSender> commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder<? extends CommandSender> assembleCommand(CommandManager<CommandSender> manager, Command.Builder<CommandSender> builder) {
        return builder
                .flag(FlagKeys.SILENT_FLAG)
                .optional("state", EnumParser.enumParser(State.class))
                .optional("player", SinglePlayerSelectorParser.singlePlayerSelectorParser())
                .handler(context -> {
                    SinglePlayerSelector selector = context.getOrDefault("player", null);
                    Player target;
                    if (selector != null) {
                        target = selector.single();
                    } else if (context.sender() instanceof Player self) {
                        target = self;
                    } else {
                        this.handleFeedback(context, MessageConstants.COMMAND_ITEM_MODEL_OBFUSCATION_TARGET_REQUIRED);
                        return;
                    }
                    State state = context.getOrDefault("state", null);
                    this.plugin().scheduler().platform().run(() -> {
                        BukkitServerPlayer player = BukkitAdaptor.adapt(target);
                        if (player != null) {
                            boolean enabled = state == null ? !player.itemModelObfuscationEnabled() : state == State.ON;
                            player.setItemModelObfuscationEnabled(enabled);
                            this.handleFeedback(context, enabled ? MessageConstants.COMMAND_ITEM_MODEL_OBFUSCATION_ON
                                    : MessageConstants.COMMAND_ITEM_MODEL_OBFUSCATION_OFF, Component.text(target.getName()));
                        }
                    }, null, target);
                });
    }

    @Override
    public String getFeatureID() {
        return "debug_item_model_obfuscation";
    }

    private enum State {
        ON, OFF
    }
}
