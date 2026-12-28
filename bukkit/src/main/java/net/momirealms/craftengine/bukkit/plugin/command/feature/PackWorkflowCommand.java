package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.ResourceOperationCoordinator;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.Suggestion;
import net.momirealms.craftengine.core.plugin.command.parser.StringParser;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import net.momirealms.craftengine.core.util.Timestamp;

public final class PackWorkflowCommand extends BukkitCommandFeature {
    public PackWorkflowCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder.required("name", StringParser.GREEDY, (context, input) -> plugin().packManager().workflowNames().stream().map(Suggestion::suggestion).toList())
                .handler(context -> {
                    if (plugin().resourceOperations().isBusy()) {
                        this.handleFailure(context, MessageConstants.COMMAND_RESOURCE_BUSY);
                        return;
                    }
                    String name = context.get("name");
                    if (!plugin().packManager().workflowNames().contains(name)) {
                        this.handleFailure(context, MessageConstants.COMMAND_WORKFLOW_UNKNOWN, Component.text(name));
                        return;
                    }
                    handleFeedback(context, MessageConstants.COMMAND_WORKFLOW_STARTED, Component.text(name));
                    CommandSourceStack source = context.source();
                    plugin().scheduler().executeAsync(() -> {
                        Timestamp timestamp = new Timestamp();
                        try {
                            plugin().packManager().runWorkflow(name);
                            long elapsed = timestamp.deltaMillis();
                            this.runForSender(source, () -> this.handleSuccess(context, MessageConstants.COMMAND_WORKFLOW_SUCCESS, Component.text(name), Component.text(elapsed)));
                        } catch (ResourceOperationCoordinator.BusyException e) {
                            this.runForSender(source, () -> this.handleFeedback(source, MessageConstants.COMMAND_RESOURCE_BUSY));
                        } catch (Exception e) {
                            plugin().logger().warn("Resource pack workflow failed: " + name, e);
                            this.runForSender(source, () -> this.handleFeedback(source, MessageConstants.COMMAND_WORKFLOW_FAILURE, Component.text(name)));
                        }
                    });
                });
    }

    @Override
    public String getFeatureID() {
        return "pack_workflow";
    }
}
