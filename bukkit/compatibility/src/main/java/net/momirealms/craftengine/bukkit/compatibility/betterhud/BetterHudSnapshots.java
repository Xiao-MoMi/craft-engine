package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import net.momirealms.craftengine.core.pack.bedrock.hud.BetterHudPack;
import net.momirealms.craftengine.core.plugin.compatibility.BetterHudProvider;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;

final class BetterHudSnapshots {
    private final Executor executor;
    private final Loader direct;
    private final long timeoutNanos;
    private volatile CompletableFuture<BetterHudProvider> current = CompletableFuture.completedFuture(null);
    private volatile BetterHudProvider ready;
    private Set<Key> fonts = Set.of();
    private Loader pending;
    private boolean running;
    private boolean waiting;
    private boolean rendered;

    BetterHudSnapshots(Executor executor, Loader direct, long timeoutMillis) {
        this.executor = executor;
        this.direct = direct;
        this.timeoutNanos = TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
    }

    synchronized void beginReload() {
        this.replace(new CompletableFuture<>());
        this.current.orTimeout(this.timeoutNanos, TimeUnit.NANOSECONDS);
        this.waiting = true;
    }

    synchronized void finishReload(Set<Key> fonts, @Nullable Loader rendered) {
        this.fonts = fonts;
        this.publish(rendered == null ? this.direct : rendered);
        this.rendered = rendered != null;
    }

    synchronized void refresh(boolean rendered, boolean loading) {
        if (!this.current.isCompletedExceptionally() && (this.waiting || (rendered && this.rendered))) {
            return;
        }
        if (loading) {
            this.beginReload();
        } else if (rendered) {
            this.replace(CompletableFuture.completedFuture(null));
        } else {
            this.publish(this.direct);
        }
    }

    synchronized void clear() {
        this.fonts = Set.of();
        this.replace(CompletableFuture.completedFuture(null));
    }

    synchronized void fail(Throwable failure) {
        this.replace(CompletableFuture.failedFuture(failure));
    }

    private void replace(CompletableFuture<BetterHudProvider> next) {
        CompletableFuture<BetterHudProvider> previous = this.current;
        this.ready = null;
        this.current = next;
        this.waiting = false;
        this.rendered = false;
        this.pending = null;
        // 先切换代次再唤醒旧的等待者，打包线程可以直接转到新一轮。
        previous.complete(null);
    }

    private void publish(Loader loader) {
        CompletableFuture<BetterHudProvider> task = new CompletableFuture<>();
        this.replace(task);
        this.pending = loader;
        task.orTimeout(this.timeoutNanos, TimeUnit.NANOSECONDS).whenComplete((result, failure) -> {
            if (failure != null) {
                synchronized (this) {
                    if (task == this.current) {
                        this.pending = null;
                    }
                }
            }
        });
        if (this.running) {
            return;
        }
        this.running = true;
        try {
            // 队列中只保留工作入口，不让每轮闭包捕获的资源包随执行器积压。
            this.executor.execute(this::drain);
        } catch (RejectedExecutionException failure) {
            this.running = false;
            this.pending = null;
            this.current.completeExceptionally(failure);
        }
    }

    private void drain() {
        while (true) {
            Loader loader;
            CompletableFuture<BetterHudProvider> task;
            synchronized (this) {
                loader = this.pending;
                if (loader == null) {
                    this.running = false;
                    return;
                }
                this.pending = null;
                task = this.current;
            }
            try {
                BetterHudProvider result = loader.load(task::isDone);
                synchronized (this) {
                    if (task == this.current && task.complete(result)) {
                        this.ready = result;
                    }
                }
            } catch (Exception | LinkageError failure) {
                task.completeExceptionally(failure);
            }
        }
    }

    @Nullable
    BetterHudProvider provider() {
        return this.ready;
    }

    BetterHudPack.Assets assets() {
        long deadline = System.nanoTime() + this.timeoutNanos;
        while (true) {
            CompletableFuture<BetterHudProvider> task = this.current;
            try {
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) {
                    throw new TimeoutException();
                }
                BetterHudProvider provider = task.get(remaining, TimeUnit.NANOSECONDS);
                // 等待期间允许新一轮重载接管，返回时布局和专用字体必须属于同一轮。
                synchronized (this) {
                    if (task == this.current) {
                        return new BetterHudPack.Assets(provider == null ? null : provider.pack(), this.fonts);
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while waiting for BetterHud", e);
            } catch (ExecutionException | TimeoutException e) {
                if (task != this.current && System.nanoTime() < deadline) {
                    continue;
                }
                throw new IllegalStateException("BetterHud did not finish loading. Keeping the previous Bedrock pack.", e);
            }
        }
    }

    @FunctionalInterface
    interface Loader {
        @Nullable
        BetterHudProvider load(BooleanSupplier cancelled);
    }
}
