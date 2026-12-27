package net.momirealms.craftengine.bukkit.plugin.scheduler;

import net.momirealms.craftengine.bukkit.plugin.scheduler.impl.AbstractBukkitExecutor;
import net.momirealms.craftengine.core.plugin.scheduler.SchedulerTask;
import net.momirealms.craftengine.core.util.VersionHelper;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

public final class EntityTask {

    private EntityTask() {
    }

    public static <E extends Entity, T> CompletableFuture<T> submit(AbstractBukkitExecutor executor, E entity, Function<E, CompletableFuture<T>> action, T skipped) {
        try {
            if (VersionHelper.hasFoliaPatch ? Bukkit.isOwnedByCurrentRegion(entity) : Bukkit.isPrimaryThread()) {
                return execute(entity, action, skipped);
            }
            CompletableFuture<E> ready = new CompletableFuture<>();
            CompletableFuture<T> result = ready.thenCompose(target -> target == null ? CompletableFuture.completedFuture(skipped) : execute(target, action, skipped));
            // Folia 在调度前移除实体时不会触发 retired。
            Runnable retired = () -> ready.complete(null);
            SchedulerTask task = executor.runLater(() -> ready.complete(entity), retired, 0, entity);
            if (task.cancelled()) {
                retired.run();
            }
            return result;
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    private static <E extends Entity, T> CompletableFuture<T> execute(E target, Function<E, CompletableFuture<T>> action, T skipped) {
        if (!target.isValid() || (target instanceof Player player && !player.isOnline())) {
            return CompletableFuture.completedFuture(skipped);
        }
        return action.apply(target);
    }
}
