package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.momirealms.craftengine.bukkit.plugin.command.ResourceCommand;
import net.momirealms.craftengine.core.pack.PackCheckResult;
import net.momirealms.craftengine.core.pack.PackDiagnostic;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.ResourceOperationCoordinator;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;

import java.util.ArrayList;
import java.util.List;

public final class CheckResourceCommand extends ResourceCommand {
    private static final int MAX_PLAYER_ROWS = 12;

    public CheckResourceCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder.handler(context -> {
            if (this.plugin().resourceOperations().isBusy()) {
                this.handleFailure(context, MessageConstants.COMMAND_RESOURCE_BUSY);
                return;
            }
            CommandSourceStack source = context.source();
            this.handleFeedback(context, MessageConstants.COMMAND_RESOURCE_CHECK_START);
            this.plugin().scheduler().executeAsync(() -> this.check(source));
        });
    }

    private void check(CommandSourceStack source) {
        PackCheckResult result;
        try (ResourceOperationCoordinator.Lease ignored = this.plugin().resourceOperations().acquire()) {
            result = this.plugin().packManager().checkPacks();
        } catch (ResourceOperationCoordinator.BusyException e) {
            this.runForSender(source, () -> this.handleFeedback(source, MessageConstants.COMMAND_RESOURCE_BUSY));
            return;
        } catch (Exception e) {
            this.plugin().logger().warn("Failed to check resource packs", e);
            this.runForSender(source, () -> this.handleFeedback(source, MessageConstants.COMMAND_RESOURCE_CHECK_FAILURE));
            return;
        }
        this.runForSender(source, () -> this.report(source, result));
    }

    private void report(CommandSourceStack source, PackCheckResult result) {
        List<PackDiagnostic> diagnostics = result.diagnostics();
        int limit = source.isPlayerSource() ? Math.min(MAX_PLAYER_ROWS, diagnostics.size()) : diagnostics.size();
        List<Component> rows = new ArrayList<>(limit);
        for (int i = 0; i < limit; i++) {
            PackDiagnostic issue = diagnostics.get(i);
            String key = issue.error() ? "check.error" : "check.warning";
            rows.add(this.translated(source, key, Component.text(issue.id()), this.diagnostic(source, issue), this.path(issue.path())));
        }
        if (!rows.isEmpty()) {
            this.handleFeedback(source, MessageConstants.COMMAND_RESOURCE_CHECK_ISSUES, Component.join(JoinConfiguration.newlines(), rows));
        }
        if (limit < diagnostics.size()) {
            for (int i = limit; i < diagnostics.size(); i++) {
                PackDiagnostic issue = diagnostics.get(i);
                this.plugin().logger().warn("[" + issue.id() + "] " + issue.message() + " (" + issue.path() + ")");
            }
            this.handleFeedback(source, MessageConstants.COMMAND_RESOURCE_CHECK_MORE, Component.text(diagnostics.size() - limit));
        }
        this.handleFeedback(
                source,
                MessageConstants.COMMAND_RESOURCE_CHECK_REPORT,
                Component.text(result.total()),
                Component.text(result.passed()),
                Component.text(result.warnings()),
                Component.text(result.errors())
        );
    }

    @Override
    public String getFeatureID() {
        return "check_resource";
    }
}
