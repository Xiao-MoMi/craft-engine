package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.core.pack.AbstractPackManager;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.Suggestion;
import net.momirealms.craftengine.core.plugin.command.parser.StringParser;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;

import java.io.IOException;
import java.util.List;

public final class SaveDefaultResourceCommand extends BukkitCommandFeature {
    private static final List<Suggestion> PATHS = List.of(
            Suggestion.suggestion("/default_assets"),
            Suggestion.suggestion("/default_feature_populator"),
            Suggestion.suggestion("/default_templates"),
            Suggestion.suggestion("/equipment3d"),
            Suggestion.suggestion("/internal"),
            Suggestion.suggestion("/legacy_armor"),
            Suggestion.suggestion("/remove_shulker_head")
    );

    public SaveDefaultResourceCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .optional("path", StringParser.GREEDY, (context, input) -> PATHS)
                .handler(this.resourceChange(context -> {
                    AbstractPackManager packManager = this.plugin().packManager();
                    String finalPath = context.getOrDefault("path", "");
                    try {
                        if (packManager.saveMissingDefaultConfigs(finalPath) == 0) {
                            this.handleFeedback(context, MessageConstants.COMMAND_RESOURCE_SAVE_DEFAULT_UNCHANGED, Component.text("resources" + finalPath));
                            return;
                        }
                    } catch (IOException | RuntimeException e) {
                        this.handleFailure(context, MessageConstants.COMMAND_RESOURCE_SAVE_DEFAULT_FAILURE);
                        this.plugin().logger().warn("Failed to save default configs", e);
                        return;
                    }
                    this.handleSuccess(context, MessageConstants.COMMAND_RESOURCE_SAVE_DEFAULT_SUCCESS, Component.text("resources" + finalPath));
                }));
    }

    @Override
    public String getFeatureID() {
        return "save_default_resource";
    }
}
