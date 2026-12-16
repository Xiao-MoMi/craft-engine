package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import kr.toxicity.hud.api.adapter.WorldWrapper;
import kr.toxicity.hud.api.player.PointedLocation;
import net.momirealms.craftengine.bedrock.text.BetterHudFrame;
import net.momirealms.craftengine.core.plugin.logger.PluginLogger;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;

final class BetterHudPointers {
    private static final Semaphore WORKERS = new Semaphore(2);
    private static final int MAX_PENDING = 1024;
    private static final long REFRESH_TICKS = 10;
    private static final PointedLocation[] EMPTY = new PointedLocation[0];
    private final Executor executor;
    private final PluginLogger logger;
    private final BetterHudLayout.Diagnostic diagnostic = new BetterHudLayout.Diagnostic("compass pointers");
    private final ArrayDeque<WeakReference<Snapshot>> queue = new ArrayDeque<>();
    private int active;

    BetterHudPointers(Executor executor, PluginLogger logger) {
        this.executor = executor;
        this.logger = logger;
    }

    Snapshot newSnapshot() {
        return new Snapshot();
    }

    private synchronized void enqueue(Snapshot snapshot) {
        if (this.queue.size() == MAX_PENDING) {
            return;
        }
        // 旧桥的任务可能还在等待上游锁。跨重载限制并发，当前桥没有可用线程时下轮重试。
        boolean start = WORKERS.tryAcquire();
        if (!start && this.active == 0) {
            return;
        }
        snapshot.pending = true;
        this.queue.addLast(snapshot.reference);
        if (start) {
            this.active++;
            try {
                this.executor.execute(this::drain);
            } catch (RejectedExecutionException ignored) {
                this.active--;
                WORKERS.release();
                this.queue.removeLast();
                snapshot.pending = false;
            }
        }
    }

    @Nullable
    private synchronized Snapshot next() {
        while (!this.queue.isEmpty()) {
            Snapshot snapshot = this.queue.removeFirst().get();
            if (snapshot != null) {
                return snapshot;
            }
        }
        this.active--;
        return null;
    }

    private void drain() {
        try {
            Snapshot snapshot;
            while ((snapshot = this.next()) != null) {
                try {
                    snapshot.capture();
                } catch (RuntimeException | LinkageError failure) {
                    this.diagnostic.report(this.logger, failure);
                } finally {
                    snapshot.pending = false;
                }
            }
        } finally {
            WORKERS.release();
        }
    }

    final class Snapshot {
        private final WeakReference<Snapshot> reference = new WeakReference<>(this);
        private final long interval = Math.ceilDiv(REFRESH_TICKS, Math.max(1, BetterHudConfig.tickSpeed()));
        private WeakReference<Set<PointedLocation>> source;
        private WorldWrapper world;
        private long last;
        private volatile boolean pending;
        private volatile PointedLocation[] targets = EMPTY;

        void request(Set<PointedLocation> points, WorldWrapper world, long tick) {
            if (this.pending) {
                return;
            }
            if (this.source == null || !this.source.refersTo(points) || !world.equals(this.world)) {
                this.source = new WeakReference<>(points);
                this.world = world;
                this.targets = EMPTY;
            } else if (tick >= this.last && tick - this.last < this.interval) {
                return;
            }
            this.last = tick;
            BetterHudPointers.this.enqueue(this);
        }

        PointedLocation[] current(WorldWrapper world) {
            return world.equals(this.world) ? this.targets : EMPTY;
        }

        private void capture() {
            Set<PointedLocation> points = this.source.get();
            if (points != null) {
                // BetterHud 持有该锁调用外部位置提供器。仅后台线程可等待，且不持有队列锁。
                synchronized (points) {
                    this.targets = this.collect(points);
                }
            }
        }

        private PointedLocation[] collect(Set<PointedLocation> points) {
            if (points.isEmpty()) {
                return EMPTY;
            }
            PointedLocation[] previous = this.targets;
            PointedLocation[] result = previous;
            int size = 0;
            for (PointedLocation point : points) {
                if (size == BetterHudFrame.MAX_SLOTS) {
                    break;
                }
                if (!this.world.equals(point.location().world())) {
                    continue;
                }
                // PointedLocation.equals 只比较名称。位置或图标变化时才复制已发布的只读数组。
                if (result == previous) {
                    if (size < previous.length && previous[size].location().equals(point.location())
                            && Objects.equals(previous[size].icon(), point.icon())) {
                        size++;
                        continue;
                    }
                    result = Arrays.copyOf(previous, Math.min(points.size(), BetterHudFrame.MAX_SLOTS));
                }
                result[size++] = point;
            }
            if (size == 0) {
                return EMPTY;
            }
            return size == result.length ? result : Arrays.copyOf(result, size);
        }
    }
}
