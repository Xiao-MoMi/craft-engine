package net.momirealms.craftengine.bukkit.plugin.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.momirealms.craftengine.bukkit.plugin.scheduler.EntityTask;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.CommandContext;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.FlagKeys;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import net.momirealms.craftengine.core.util.VersionHelper;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;

public abstract class TargetCommand extends BukkitCommandFeature {

    protected TargetCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    protected final void runAt(CommandContext context, Location location, Supplier<Outcome> action) {
        this.complete(context, this.supplyAt(location, action));
    }

    protected final <T> CompletableFuture<T> supplyAt(Location location, Supplier<T> action) {
        if (VersionHelper.hasFoliaPatch ? Bukkit.isOwnedByCurrentRegion(location.getWorld(), location.getBlockX() >> 4, location.getBlockZ() >> 4) : Bukkit.isPrimaryThread()) {
            return CompletableFuture.completedFuture(action.get());
        }
        return CompletableFuture.supplyAsync(action, runnable -> this.plugin().scheduler().platform().run(runnable, location));
    }

    protected static boolean ownsChunks(World world, int minX, int minZ, int maxX, int maxZ) {
        if (!VersionHelper.hasFoliaPatch) {
            return true;
        }
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                if (!Bukkit.isOwnedByCurrentRegion(world, x, z)) {
                    return false;
                }
            }
        }
        return true;
    }

    protected final <E extends Entity> void runForEntity(CommandContext context, E entity, Function<E, Outcome> action) {
        this.applyToEntities(context, List.of(entity), target -> CompletableFuture.completedFuture(action.apply(target)), (size, count) -> Outcome.SUCCESS);
    }

    protected final <E extends Entity> void applyToEntities(CommandContext context, Collection<E> targets, Function<E, CompletableFuture<Outcome>> action, BiFunction<Integer, Integer, Outcome> success) {
        List<CompletableFuture<Outcome>> results = new ArrayList<>(targets.size());
        for (E target : targets) {
            results.add(EntityTask.submit(this.plugin().scheduler().platform(), target, action, Outcome.SKIPPED).exceptionally(this::failed));
        }
        this.complete(context, combine(results, success));
    }

    static CompletableFuture<Outcome> combine(List<CompletableFuture<Outcome>> results, BiFunction<Integer, Integer, Outcome> success) {
        CompletableFuture<Void> complete = CompletableFuture.allOf(results.toArray(CompletableFuture[]::new));
        boolean synchronous = complete.isDone();
        return complete.thenApply(ignored -> {
            int failed = 0;
            int skipped = 0;
            int count = 0;
            Component commonFailure = results.isEmpty() ? null : results.get(0).join().message;
            for (CompletableFuture<Outcome> future : results) {
                Outcome outcome = future.join();
                if (results.size() == 1 && outcome.message != null) {
                    return outcome;
                }
                if (!Objects.equals(commonFailure, outcome.message)) {
                    commonFailure = null;
                }
                switch (outcome.status) {
                    case FAILED -> failed++;
                    case SKIPPED -> skipped++;
                    case SUCCESS -> count += outcome.count;
                }
            }
            int succeeded = results.size() - failed - skipped;
            Outcome result = succeeded > 0 ? success.apply(succeeded, count) : null;
            if (result != null && succeeded == results.size() && (synchronous || result.message != null)) {
                return result;
            }
            if (failed == results.size() && commonFailure != null) {
                return Outcome.failure(commonFailure);
            }
            TranslatableComponent summary = MessageConstants.COMMAND_TARGETS_INCOMPLETE.arguments(Component.text(succeeded), Component.text(failed), Component.text(skipped));
            if (result == null) {
                return Outcome.failure(summary);
            }
            // 部分成功只发送一次汇总，保留成功操作的广播标记。
            if (count > 0) {
                return new Outcome(Status.SUCCESS, count, result.message, summary, result.changed);
            }
            return new Outcome(Status.SUCCESS, 0, summary, null, result.changed);
        });
    }

    private Outcome failed(Throwable error) {
        this.plugin().logger().warn("Failed to execute " + this.getFeatureID(), error);
        return Outcome.failure(Component.translatable("exception.unexpected"));
    }

    protected final void complete(CommandContext context, CompletableFuture<Outcome> result) {
        CompletableFuture<Outcome> task = result.exceptionally(this::failed);
        if (task.isDone()) {
            this.report(context, task.join(), true);
            return;
        }
        task.thenAccept(outcome -> this.runForSender(context.source(), () -> this.report(context, outcome, false)))
                .exceptionally(error -> {
                    this.plugin().logger().warn("Failed to report " + this.getFeatureID(), error);
                    return null;
                });
    }

    private void report(CommandContext context, Outcome outcome, boolean synchronous) {
        boolean failure = synchronous && outcome.status != Status.SUCCESS;
        if (context.flags().hasFlag(FlagKeys.SILENT) || outcome.message == null) {
            if (failure) {
                context.fail();
            }
            return;
        }
        if (outcome.message instanceof TranslatableComponent key) {
            Component rendered = this.plugin().translationManager().render(key, context.source().locale());
            if (outcome.summary != null) {
                rendered = rendered.appendNewline().append(this.plugin().translationManager().render(outcome.summary, context.source().locale()));
            }
            if (failure) {
                context.fail(rendered);
            } else if (outcome.changed) {
                this.handleSuccess(context.source(), key.key(), rendered);
            } else {
                this.commandManager.handleCommandFeedback(context.source(), key.key(), rendered);
            }
        } else if (failure) {
            context.fail(outcome.message);
        } else {
            context.source().sendMessage(outcome.message);
        }
    }

    enum Status {
        SUCCESS, FAILED, SKIPPED
    }

    protected record Outcome(Status status, int count, @Nullable Component message, @Nullable TranslatableComponent summary, boolean changed) {
        public static final Outcome SUCCESS = new Outcome(Status.SUCCESS, 0, null, null, false);
        public static final Outcome FAILED = new Outcome(Status.FAILED, 0, null, null, false);
        public static final Outcome SKIPPED = new Outcome(Status.SKIPPED, 0, null, null, false);

        public static Outcome success(Component message) {
            return new Outcome(Status.SUCCESS, 0, message, null, false);
        }

        public static Outcome changed(Component message) {
            return new Outcome(Status.SUCCESS, 0, message, null, true);
        }

        public static Outcome counted(int count) {
            return new Outcome(Status.SUCCESS, count, null, null, false);
        }

        public static Outcome failure(Component message) {
            return new Outcome(Status.FAILED, 0, message, null, false);
        }
    }
}
