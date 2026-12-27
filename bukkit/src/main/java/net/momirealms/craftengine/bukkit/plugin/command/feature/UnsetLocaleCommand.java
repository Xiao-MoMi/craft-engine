package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.plugin.command.parser.SelectorParser;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.FlagKeys;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;

public final class UnsetLocaleCommand extends PlayerTargetCommand {

    public UnsetLocaleCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .flag(FlagKeys.SILENT_FLAG)
                .required("player", SelectorParser.PLAYER)
                .handler(context -> {
                    this.applyToPlayer(context, context.get("player"), serverPlayer -> {
                        serverPlayer.setSelectedLocale(null);
                        return MessageConstants.COMMAND_LOCALE_UNSET_SUCCESS.arguments(Component.text(serverPlayer.name()));
                    });
                });
    }

    @Override
    public String getFeatureID() {
        return "unset_locale";
    }
}
