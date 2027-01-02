package net.momirealms.craftengine.bukkit.plugin.command.debug;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.FlagKeys;
import net.momirealms.craftengine.core.plugin.command.Suggestion;
import net.momirealms.craftengine.core.plugin.command.parser.StringParser;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;

import java.io.IOException;

public final class DisableResourceCommand extends BukkitCommandFeature {

    public DisableResourceCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .flag(FlagKeys.SILENT_FLAG)
                .required("pack", StringParser.GREEDY_FLAG_YIELDING, (context, input) -> this.plugin().packManager().loadedPacks().stream()
                        .filter(Pack::configuredEnabled)
                        .map(pack -> Suggestion.suggestion(pack.id()))
                        .toList())
                .handler(this.resourceChange(context -> {
                    String packId = context.get("pack");
                    try {
                        if (!this.plugin().packManager().setPackEnabled(packId, false)) {
                            this.handleFailure(context, MessageConstants.COMMAND_RESOURCE_DISABLE_FAILURE, Component.text(packId));
                            return;
                        }
                    } catch (IOException e) {
                        this.plugin().logger().warn("Could not update pack.yml for resource " + packId, e);
                        this.handleFailure(context, MessageConstants.COMMAND_RESOURCE_DISABLE_FAILURE, Component.text(packId));
                        return;
                    }
                    this.handleSuccess(context, MessageConstants.COMMAND_RESOURCE_DISABLE_SUCCESS, Component.text(packId));
                }));
    }

    @Override
    public String getFeatureID() {
        return "disable_resource";
    }
}
