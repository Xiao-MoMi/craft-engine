package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.FlagKeys;
import net.momirealms.craftengine.core.plugin.command.Suggestion;
import net.momirealms.craftengine.core.plugin.command.parser.StringParser;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;

import java.io.IOException;

public final class EnableResourceCommand extends BukkitCommandFeature {

    public EnableResourceCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .flag(FlagKeys.SILENT_FLAG)
                .required("pack", StringParser.GREEDY_FLAG_YIELDING, (context, input) -> plugin().packManager().loadedPacks().stream().filter(pack -> !pack.enabled()).map(pack -> Suggestion.suggestion(pack.name())).toList())
                .handler(this.resourceChange(context -> {
                    String packFolder = context.get("pack");
                    try {
                        if (!plugin().packManager().setPackEnabled(packFolder, true)) {
                            this.handleFailure(context, MessageConstants.COMMAND_RESOURCE_ENABLE_FAILURE, Component.text(packFolder));
                            return;
                        }
                    } catch (IOException e) {
                        plugin().logger().warn("Could not update pack.yml for resource " + packFolder, e);
                        this.handleFailure(context, MessageConstants.COMMAND_RESOURCE_ENABLE_FAILURE, Component.text(packFolder));
                        return;
                    }
                    this.handleSuccess(context, MessageConstants.COMMAND_RESOURCE_ENABLE_SUCCESS, Component.text(packFolder));
                }));
    }

    @Override
    public String getFeatureID() {
        return "enable_resource";
    }
}
