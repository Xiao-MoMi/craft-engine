package net.momirealms.craftengine.bukkit.plugin.network.configuration;

import io.netty.channel.EventLoop;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.api.event.AsyncPlayerConfigurationEvent;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.bukkit.util.EventUtils;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.plugin.network.configuration.ConfigurationTask;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Objects;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

@ApiStatus.Internal
public final class ConfigurationTasks {
    private static final Comparator<Task> BY_PRIORITY = Comparator.comparingInt(task -> task.priority);
    private final BukkitServerPlayer player;
    private final EventLoop eventLoop;
    private final ArrayList<Task> pending = new ArrayList<>(2);
    private boolean collecting = true;
    private boolean closed;
    @Nullable
    private Task current;
    @Nullable
    private Runnable resume;
    @Nullable
    private ScheduledFuture<?> timer;

    private ConfigurationTasks(BukkitServerPlayer player) {
        this.player = player;
        this.eventLoop = player.nettyChannel().eventLoop();
    }

    @Nullable
    public static ConfigurationTasks collect(BukkitServerPlayer player) {
        if (AsyncPlayerConfigurationEvent.getHandlerList().getRegisteredListeners().length == 0) {
            return null;
        }
        ConfigurationTasks tasks = new ConfigurationTasks(player);
        try {
            EventUtils.fireAndForget(new AsyncPlayerConfigurationEvent(player, tasks::enqueue));
        } finally {
            tasks.collecting = false;
        }
        if (tasks.pending.isEmpty()) {
            return null;
        }
        tasks.pending.sort(BY_PRIORITY);
        return tasks;
    }

    private void enqueue(int priority, Duration timeout, Consumer<ConfigurationTask> start) {
        if (!this.eventLoop.inEventLoop() || !this.collecting) {
            throw new IllegalStateException("Configuration tasks must be registered during the configuration event");
        }
        if (!timeout.isPositive()) {
            throw new IllegalArgumentException("Configuration task timeout must be positive");
        }
        this.pending.add(new Task(priority, TimeUnit.NANOSECONDS.convert(timeout), Objects.requireNonNull(start, "start")));
    }

    public void start(Runnable resume) {
        synchronized (this) {
            if (this.closed || this.resume != null) {
                return;
            }
            this.resume = resume;
        }
        this.advance();
    }

    @Nullable
    public synchronized Consumer<ConfigurationTask> currentAction() {
        Task task = this.current;
        return task == null || task.expired() ? null : task.start;
    }

    private void advance() {
        try {
            Task task;
            Runnable continuation;
            synchronized (this) {
                if (this.closed || !this.player.isConfiguring()) {
                    this.cancel();
                    return;
                }
                task = this.pending.isEmpty() ? null : this.pending.removeFirst();
                this.current = task;
                continuation = this.resume;
                if (task != null) {
                    task.startedAt = System.nanoTime();
                    this.timer = this.eventLoop.schedule(task::timeout, task.timeoutNanos, TimeUnit.NANOSECONDS);
                }
            }
            if (task != null) {
                task.start.accept(task);
            } else if (continuation != null) {
                continuation.run();
                this.cancel();
            }
        } catch (Throwable cause) {
            this.fail(cause);
        }
    }

    private synchronized boolean finish(Task task, @Nullable Component reason) {
        if (this.current != task || task.expired() || !this.player.isConfiguring()) {
            return false;
        }
        // Reserve the result immediately, but never run the next plugin inside this callback.
        this.releaseCurrent();
        try {
            this.eventLoop.execute(() -> this.proceed(reason));
            return true;
        } catch (RejectedExecutionException e) {
            this.cancel();
            return false;
        }
    }

    private void proceed(@Nullable Component reason) {
        synchronized (this) {
            if (this.closed || !this.player.isConfiguring()) {
                this.cancel();
                return;
            }
        }
        if (reason != null) {
            this.disconnect(null, reason);
            return;
        }
        try {
            this.player.clearConfigurationDialog();
        } catch (Throwable cause) {
            this.fail(cause);
            return;
        }
        this.advance();
    }

    public void fail(Throwable cause) {
        this.player.plugin().logger().warn("Configuration task failed for " + this.player.name(), cause);
        this.disconnect(null, Component.translatable("multiplayer.disconnect.configuration_error"));
    }

    private void disconnect(@Nullable Task timedOut, Component reason) {
        synchronized (this) {
            if (this.closed || (timedOut != null && this.current != timedOut)) {
                return;
            }
            this.cancel();
        }
        if (!this.player.isConfiguring()) {
            return;
        }
        try {
            this.player.kick(reason);
        } catch (Throwable cause) {
            this.player.nettyChannel().close();
            this.player.plugin().logger().warn("Failed to disconnect " + this.player.name() + " during configuration", cause);
        }
    }

    public synchronized void cancel() {
        this.closed = true;
        this.pending.clear();
        this.resume = null;
        this.releaseCurrent();
    }

    private void releaseCurrent() {
        this.current = null;
        ScheduledFuture<?> timer = this.timer;
        if (timer != null) {
            timer.cancel(false);
            this.timer = null;
        }
    }

    private final class Task implements ConfigurationTask {
        private final int priority;
        private final long timeoutNanos;
        private final Consumer<ConfigurationTask> start;
        private long startedAt;

        private Task(int priority, long timeoutNanos, Consumer<ConfigurationTask> start) {
            this.priority = priority;
            this.timeoutNanos = timeoutNanos;
            this.start = start;
        }

        private boolean expired() {
            return System.nanoTime() - this.startedAt >= this.timeoutNanos;
        }

        private void timeout() {
            ConfigurationTasks.this.disconnect(this, Component.translatable("disconnect.timeout"));
        }

        @Override
        @NotNull
        public Player player() {
            return ConfigurationTasks.this.player;
        }

        @Override
        public boolean complete() {
            return ConfigurationTasks.this.finish(this, null);
        }

        @Override
        public boolean disconnect(@NotNull Component reason) {
            return ConfigurationTasks.this.finish(this, Objects.requireNonNull(reason, "reason"));
        }
    }
}
