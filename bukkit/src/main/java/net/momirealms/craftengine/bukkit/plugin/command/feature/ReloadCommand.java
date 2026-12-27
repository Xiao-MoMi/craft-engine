package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.core.pack.workflow.PackWorkflowSequence;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.ResourceOperationCoordinator;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.FlagKeys;
import net.momirealms.craftengine.core.plugin.command.parser.EnumParser;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import net.momirealms.craftengine.core.plugin.locale.TranslationManager;
import net.momirealms.craftengine.core.util.Timestamp;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;


public final class ReloadCommand extends BukkitCommandFeature<CommandSender> {
    public ReloadCommand(CraftEngineCommandManager<CommandSender> commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @SuppressWarnings("DuplicatedCode")
    @Override
    public Command.Builder<? extends CommandSender> assembleCommand(Command.Builder<CommandSender> builder) {
        return builder
                .flag(FlagKeys.SILENT_FLAG)
                .optional("content", EnumParser.enumParser(ReloadArgument.class))
                .handler(context -> {
                    if (plugin().resourceOperations().isBusy()) {
                        handleFeedback(context, MessageConstants.COMMAND_RESOURCE_BUSY);
                        return;
                    }
                    ReloadArgument argument = context.getOrDefault("content", ReloadArgument.CONFIG);
                    if (argument == ReloadArgument.CONFIG || argument == ReloadArgument.RECIPE) {
                        plugin().reloadPlugin(plugin().scheduler().async(), r -> plugin().scheduler().platform().run(r), argument == ReloadArgument.RECIPE, true).thenAccept(reloadResult -> {
                            if (reloadResult.success()) {
                                handleFeedback(context, MessageConstants.COMMAND_RELOAD_CONFIG_SUCCESS,
                                        Component.text(reloadResult.asyncTime() + reloadResult.syncTime()),
                                        Component.text(reloadResult.asyncTime()),
                                        Component.text(reloadResult.syncTime())
                                );
                                if (reloadResult.issues() != 0 && context.sender() instanceof Player) {
                                    handleFeedback(context, MessageConstants.COMMAND_RELOAD_CONFIG_ISSUES, Component.text(reloadResult.issues()));
                                }
                            } else {
                                handleFeedback(context, MessageConstants.COMMAND_RELOAD_CONFIG_FAILURE);
                            }
                        });
                    } else if (argument == ReloadArgument.PACK) {
                        plugin().scheduler().executeAsync(() -> {
                            try {
                                Timestamp timestamp = new Timestamp();
                                plugin().packManager().triggerWorkflows(PackWorkflowSequence.RELOAD_PACK);
                                handleFeedback(context, MessageConstants.COMMAND_RELOAD_PACK_SUCCESS, Component.text(timestamp.deltaMillis()));
                            } catch (ResourceOperationCoordinator.BusyException e) {
                                handleFeedback(context, MessageConstants.COMMAND_RESOURCE_BUSY);
                            } catch (Throwable e) {
                                plugin().logger().warn(TranslationManager.message("resource_pack.workflow.trigger_failed", PackWorkflowSequence.RELOAD_PACK), e);
                                handleFeedback(context, MessageConstants.COMMAND_RELOAD_PACK_FAILURE);
                            }
                        });
                    } else if (argument == ReloadArgument.HOST) {
                        plugin().reloadPlugin(plugin().scheduler().async(), r -> plugin().scheduler().platform().run(r), false, true, false, true).thenAccept(reloadResult -> {
                            if (reloadResult.success()) {
                                handleFeedback(context, MessageConstants.COMMAND_RELOAD_CONFIG_SUCCESS,
                                        Component.text(reloadResult.asyncTime() + reloadResult.syncTime()),
                                        Component.text(reloadResult.asyncTime()),
                                        Component.text(reloadResult.syncTime())
                                );
                                if (reloadResult.issues() != 0 && context.sender() instanceof Player) {
                                    handleFeedback(context, MessageConstants.COMMAND_RELOAD_CONFIG_ISSUES, Component.text(reloadResult.issues()));
                                }
                            } else {
                                handleFeedback(context, MessageConstants.COMMAND_RELOAD_CONFIG_FAILURE);
                            }
                        });
                    } else if (argument == ReloadArgument.ALL) {
                        plugin().reloadPlugin(plugin().scheduler().async(), r -> plugin().scheduler().platform().run(r), Config.reloadRecipesOnAll(), true, true, false).thenAcceptAsync(reloadResult -> {
                            if (reloadResult.success()) {
                                handleFeedback(context, MessageConstants.COMMAND_RELOAD_CONFIG_SUCCESS,
                                        Component.text(reloadResult.asyncTime() + reloadResult.syncTime()),
                                        Component.text(reloadResult.asyncTime()),
                                        Component.text(reloadResult.syncTime())
                                );
                                if (reloadResult.issues() != 0 && context.sender() instanceof Player) {
                                    handleFeedback(context, MessageConstants.COMMAND_RELOAD_CONFIG_ISSUES, Component.text(reloadResult.issues()));
                                }
                                try {
                                    Timestamp timestamp = new Timestamp();
                                    plugin().packManager().triggerWorkflows(PackWorkflowSequence.RELOAD_PACK);
                                    handleFeedback(context, MessageConstants.COMMAND_RELOAD_PACK_SUCCESS, Component.text(timestamp.deltaMillis()));
                                } catch (ResourceOperationCoordinator.BusyException e) {
                                    handleFeedback(context, MessageConstants.COMMAND_RESOURCE_BUSY);
                                } catch (Throwable e) {
                                    plugin().logger().warn(TranslationManager.message("resource_pack.workflow.trigger_failed", PackWorkflowSequence.RELOAD_PACK), e);
                                    handleFeedback(context, MessageConstants.COMMAND_RELOAD_PACK_FAILURE);
                                }
                            } else {
                                handleFeedback(context, MessageConstants.COMMAND_RELOAD_CONFIG_FAILURE);
                            }
                        }, plugin().scheduler().async());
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
