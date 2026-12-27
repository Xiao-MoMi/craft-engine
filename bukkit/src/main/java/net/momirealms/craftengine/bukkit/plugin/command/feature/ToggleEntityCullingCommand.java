package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.momirealms.craftengine.bukkit.plugin.command.parser.SelectorParser;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.FlagKeys;
import net.momirealms.craftengine.core.plugin.command.parser.BooleanParser;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;


public final class ToggleEntityCullingCommand extends PlayerTargetCommand {

    public ToggleEntityCullingCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .flag(FlagKeys.SILENT_FLAG)
                .required("player", SelectorParser.PLAYER)
                .optional("state", BooleanParser.INSTANCE)
                .handler(context -> {
                    if (!Config.enableEntityCulling()) {
                        context.fail(Component.text("Entity culling is not enabled on this server").color(NamedTextColor.RED));
                        return;
                    }
                    Boolean state = context.getOrDefault("state", null);
                    this.applyToPlayer(context, context.get("player"), serverPlayer -> {
                        boolean enabled = state == null ? !serverPlayer.enableEntityCulling() : state;
                        serverPlayer.setEnableEntityCulling(enabled);
                        return MessageConstants.COMMAND_TOGGLE_ENTITY_CULLING_SUCCESS.arguments(Component.text(enabled), Component.text(serverPlayer.name()));
                    });
                });
    }

    @Override
    public String getFeatureID() {
        return "toggle_entity_culling";
    }
}
