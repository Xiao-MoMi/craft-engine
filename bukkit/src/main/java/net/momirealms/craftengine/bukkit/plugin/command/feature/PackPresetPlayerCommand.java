package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.Suggestion;
import net.momirealms.craftengine.core.plugin.command.parser.StringParser;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;

public final class PackPresetPlayerCommand extends BukkitCommandFeature {
    public static final String PRESET_PERMISSION_PREFIX = "ce.resourcepack.preset.";

    public PackPresetPlayerCommand(CraftEngineCommandManager manager, CraftEngine plugin) {
        super(manager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .playerOnly()
                .required("preset", StringParser.GREEDY, (context, input) -> plugin().packManager().packPresets().keySet().stream()
                                .filter(name -> context.source().hasPermission(PRESET_PERMISSION_PREFIX + name))
                                .map(Suggestion::suggestion).toList())
                .handler(context -> {
                    CommandSourceStack source = context.source();
                    String preset = context.get("preset");
                    if (!plugin().packManager().packPresets().containsKey(preset)) {
                        this.handleFailure(context, MessageConstants.COMMAND_PACK_PRESET_UNKNOWN, Component.text(preset));
                        return;
                    }
                    // 预设权限授权整个组合，避免一键切换受每个单包权限的组合影响。
                    if (!source.hasPermission(PRESET_PERMISSION_PREFIX + preset)) {
                        this.handleFailure(context, MessageConstants.COMMAND_PACK_PRESET_NO_PERMISSION, Component.text(preset));
                        return;
                    }
                    BukkitServerPlayer player = this.requirePlayer(context);
                    String playerName = player.name();
                    this.plugin().packManager().applyPackPreset(player.uuid(), preset).whenComplete((changed, error) -> this.runForSender(source, () -> {
                        if (error != null) {
                            plugin().logger().warn("Failed to apply resource pack preset " + preset + " for " + playerName, error);
                            this.handleFeedback(source, MessageConstants.COMMAND_PACK_PRESET_FAILURE, Component.text(preset));
                        } else if (!changed) {
                            this.handleFeedback(source, MessageConstants.COMMAND_PACK_PRESET_UNCHANGED, Component.text(preset));
                        } else {
                            this.handleSuccess(context, MessageConstants.COMMAND_PACK_PRESET_SUCCESS, Component.text(preset));
                        }
                    }));
                });
    }

    @Override
    public String getFeatureID() {
        return "pack_preset_player";
    }
}
