package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.core.pack.workflow.PackWorkflowSequence;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.ReloadOptions;
import net.momirealms.craftengine.core.plugin.ResourceOperationCoordinator;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CommandContext;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.FlagKeys;
import net.momirealms.craftengine.core.plugin.command.parser.EnumParser;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import net.momirealms.craftengine.core.plugin.locale.TranslationManager;
import net.momirealms.craftengine.core.util.Timestamp;

public final class ReloadCommand extends BukkitCommandFeature {
    public ReloadCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .flag(FlagKeys.SILENT_FLAG)
                .optional("content", EnumParser.enumParser(ReloadArgument.class))
                .handler(context -> {
                    if (plugin().resourceOperations().isBusy()) {
                        this.handleFailure(context, MessageConstants.COMMAND_RESOURCE_BUSY);
                        return;
                    }
                    ReloadArgument argument = context.getOrDefault("content", ReloadArgument.CONFIG);
                    if (argument == ReloadArgument.PACK) {
                        this.reloadPack(context);
                        return;
                    }
                    boolean recipes = argument == ReloadArgument.RECIPE || (argument == ReloadArgument.ALL && Config.reloadRecipesOnAll());
                    ReloadOptions options = ReloadOptions.builder()
                            .asyncExecutor(this.plugin().scheduler().async())
                            .syncExecutor(task -> this.plugin().scheduler().platform().run(task))
                            .reloadRecipe(recipes)
                            .callEvent(true)
                            .reloadPack(argument == ReloadArgument.ALL)
                            .reloadHost(argument == ReloadArgument.HOST)
                            .build();
                    this.plugin().reloadPlugin(options).whenComplete((result, error) -> {
                        if (error != null) {
                            this.plugin().logger().warn("Failed to reload configuration", error);
                        }
                        this.runForSender(context.source(), () -> this.reportReload(context, result));
                        if (argument == ReloadArgument.ALL && result != null && result.success()) {
                            this.reloadPack(context);
                        }
                    });
                });
    }

    private void reportReload(CommandContext context, CraftEngine.ReloadResult result) {
        if (result == null || !result.success()) {
            this.handleFeedback(context, MessageConstants.COMMAND_RELOAD_CONFIG_FAILURE);
            return;
        }
        this.handleFeedback(context, MessageConstants.COMMAND_RELOAD_CONFIG_SUCCESS, Component.text(result.asyncTime() + result.syncTime()), Component.text(result.asyncTime()), Component.text(result.syncTime()));
        if (result.issues() != 0 && context.source().isPlayerSource()) {
            this.handleFeedback(context, MessageConstants.COMMAND_RELOAD_CONFIG_ISSUES, Component.text(result.issues()));
        }
    }

    private void reloadPack(CommandContext context) {
        this.plugin().scheduler().executeAsync(() -> {
            try {
                Timestamp timestamp = new Timestamp();
                this.plugin().packManager().triggerWorkflows(PackWorkflowSequence.RELOAD_PACK);
                long elapsed = timestamp.deltaMillis();
                this.runForSender(context.source(), () -> this.handleFeedback(context, MessageConstants.COMMAND_RELOAD_PACK_SUCCESS, Component.text(elapsed)));
            } catch (ResourceOperationCoordinator.BusyException e) {
                this.runForSender(context.source(), () -> this.handleFeedback(context, MessageConstants.COMMAND_RESOURCE_BUSY));
            } catch (Exception e) {
                this.plugin().logger().warn(TranslationManager.message("resource_pack.workflow.trigger_failed", PackWorkflowSequence.RELOAD_PACK), e);
                this.runForSender(context.source(), () -> this.handleFeedback(context, MessageConstants.COMMAND_RELOAD_PACK_FAILURE));
            }
        });
    }

    @Override
    public String getFeatureID() {
        return "reload";
    }

    public enum ReloadArgument {
        CONFIG,
        RECIPE,
        PACK,
        HOST,
        ALL
    }
}
