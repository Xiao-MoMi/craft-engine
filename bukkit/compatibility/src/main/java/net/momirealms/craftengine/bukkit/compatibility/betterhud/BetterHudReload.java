package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import net.momirealms.craftengine.core.pack.bedrock.hud.BetterHudPack;
import net.momirealms.craftengine.core.plugin.compatibility.BetterHudProvider;
import net.momirealms.craftengine.core.plugin.logger.PluginLogger;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.Set;
import java.util.concurrent.*;
import java.util.function.Function;

final class BetterHudReload {
    private final Executor executor;
    private final PluginLogger logger;
    private final Object compilation = new Object();
    private volatile CompletableFuture<Result> current;
    private Settings settings;
    private Function<Settings, Result> pending;

    BetterHudReload(Executor executor, PluginLogger logger) {
        this.executor = executor;
        this.logger = logger;
    }

    synchronized void configure(@Nullable Settings settings) {
        if (!Objects.equals(this.settings, settings)) {
            this.settings = settings;
            this.replace(null);
        }
    }

    void begin() {
        // BetterHud 在开始回调返回后清空布局表，不能与上一轮的编译同时访问。
        synchronized (this.compilation) {
            synchronized (this) {
                this.replace(this.settings == null ? null : new CompletableFuture<>());
            }
        }
    }

    private void replace(@Nullable CompletableFuture<Result> next) {
        CompletableFuture<Result> previous = this.current;
        this.current = next;
        this.pending = null;
        if (previous != null) {
            previous.cancel(false);
        }
    }

    synchronized void submit(Function<Settings, Result> compiler) {
        CompletableFuture<Result> target = this.current;
        if (target == null) {
            return;
        }
        // 只让当前任务持有资源包。执行器里排队的入口不捕获旧资源。
        this.pending = compiler;
        try {
            this.executor.execute(this::compile);
        } catch (RejectedExecutionException failure) {
            this.pending = null;
            target.completeExceptionally(failure);
            this.logger.warn("Failed to schedule BetterHud compilation", failure);
        }
    }

    private void compile() {
        synchronized (this.compilation) {
            CompletableFuture<Result> target;
            Function<Settings, Result> compiler;
            Settings settings;
            synchronized (this) {
                if (this.pending == null) {
                    return;
                }
                compiler = this.pending;
                this.pending = null;
                target = this.current;
                settings = this.settings;
            }
            try {
                target.complete(compiler.apply(settings));
            } catch (RuntimeException | LinkageError failure) {
                if (target.completeExceptionally(failure)) {
                    this.logger.warn("Failed to compile BetterHud for Bedrock", failure);
                }
            }
        }
    }

    synchronized void fail(Throwable failure) {
        if (this.current != null) {
            this.current.completeExceptionally(failure);
        }
    }

    @Nullable
    BetterHudProvider provider() {
        CompletableFuture<Result> task = this.current;
        return task != null && task.state() == Future.State.SUCCESS ? task.resultNow().provider : null;
    }

    BetterHudPack.Assets assets() {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        while (true) {
            CompletableFuture<Result> task = this.current;
            if (task == null) {
                throw new IllegalStateException("Reload BetterHud before generating the Bedrock pack");
            }
            try {
                Result result = task.get(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
                if (task == this.current) {
                    return new BetterHudPack.Assets(result.provider.pack(), result.fonts);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while waiting for BetterHud", e);
            } catch (TimeoutException e) {
                throw new IllegalStateException("Timed out waiting for BetterHud. Keeping the previous Bedrock pack.", e);
            } catch (CancellationException | ExecutionException e) {
                if (task == this.current || System.nanoTime() >= deadline) {
                    throw new IllegalStateException("BetterHud failed to load. Keeping the previous Bedrock pack.", e instanceof ExecutionException ? e.getCause() : e);
                }
            }
        }
    }

    record Settings(boolean rendered, int refreshTicks, int staticGuiScale) {
        Settings {
            if (rendered) {
                refreshTicks = 0;
            }
        }
    }

    record Result(BetterHudProvider provider, Set<Key> fonts) {
    }
}
