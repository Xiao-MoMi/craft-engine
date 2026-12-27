package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.CommandContext;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import net.momirealms.craftengine.core.plugin.scheduler.SchedulerTask;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;

abstract class PlayerTargetCommand extends BukkitCommandFeature {
    protected enum Outcome {
        SUCCESS, FAILED, SKIPPED
    }

    PlayerTargetCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Nullable
    protected final BukkitServerPlayer targetPlayer(CommandContext context) {
        BukkitServerPlayer player = BukkitAdaptor.adapt(context.<Player>get("player"));
        if (player == null || !player.isOnline()) {
            this.handleFailure(context, MessageConstants.COMMAND_TARGETS_INCOMPLETE, Component.text(0), Component.text(0), Component.text(1));
            return null;
        }
        return player;
    }

    protected final void applyToPlayers(CommandContext context, Collection<Player> players, Function<BukkitServerPlayer, CompletableFuture<Outcome>> action, Consumer<Component> success) {
        Component target = players.size() == 1 ? Component.text(players.iterator().next().getName()) : Component.text(players.size());
        List<CompletableFuture<Outcome>> results = new ArrayList<>(players.size());
        for (Player player : players) {
            results.add(this.submit(player, action));
        }
        CompletableFuture<Void> complete = CompletableFuture.allOf(results.toArray(CompletableFuture[]::new));
        if (complete.isDone()) {
            this.finish(context, results, target, success, true);
        } else {
            complete.thenRunAsync(() -> this.finish(context, results, target, success, false), this.plugin().scheduler().platform());
        }
    }

    private CompletableFuture<Outcome> submit(Player player, Function<BukkitServerPlayer, CompletableFuture<Outcome>> action) {
        CompletableFuture<Player> ready = new CompletableFuture<>();
        CompletableFuture<Outcome> result = ready.thenCompose(target -> {
            BukkitServerPlayer serverPlayer = target == null ? null : BukkitAdaptor.adapt(target);
            if (serverPlayer == null || !serverPlayer.isOnline()) {
                return CompletableFuture.completedFuture(Outcome.SKIPPED);
            }
            return action.apply(serverPlayer);
        }).exceptionally(error -> {
            this.plugin().logger().warn("Failed to execute " + this.getFeatureID() + " for " + player.getName(), error);
            return Outcome.FAILED;
        });
        // Folia 在调度前移除实体时不调用 retired。Bukkit 同步完成也会返回已取消的占位任务。
        Runnable retired = () -> ready.complete(null);
        try {
            SchedulerTask task = this.plugin().scheduler().platform().runLater(() -> ready.complete(player), retired, 0, player);
            if (task.cancelled()) {
                retired.run();
            }
        } catch (RuntimeException e) {
            ready.completeExceptionally(e);
        }
        return result;
    }

    private void finish(CommandContext context, List<CompletableFuture<Outcome>> results, Component target, Consumer<Component> success, boolean synchronous) {
        int failed = 0;
        int skipped = 0;
        for (CompletableFuture<Outcome> result : results) {
            switch (result.join()) {
                case FAILED -> failed++;
                case SKIPPED -> skipped++;
            }
        }
        int succeeded = results.size() - failed - skipped;
        if (succeeded == 0 && synchronous) {
            this.handleFailure(context, MessageConstants.COMMAND_TARGETS_INCOMPLETE, Component.text(0), Component.text(failed), Component.text(skipped));
        } else if (succeeded != results.size()) {
            this.handleFeedback(context, MessageConstants.COMMAND_TARGETS_INCOMPLETE, Component.text(succeeded), Component.text(failed), Component.text(skipped));
        } else {
            success.accept(target);
        }
    }
}
