package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import kr.toxicity.hud.api.adapter.WorldWrapper;
import kr.toxicity.hud.api.player.PointedLocation;
import net.momirealms.craftengine.bedrock.text.BetterHudFrame;
import net.momirealms.craftengine.core.plugin.logger.PluginLogger;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Executor;

final class BetterHudPointers {
    private static final int MAX_WORKERS = 2;
    private static final int MAX_PENDING = 1024;
    private static final long REFRESH_TICKS = 10;
    private static final PointedLocation[] EMPTY = new PointedLocation[0];
    private final Executor executor;
    private final PluginLogger logger;
    private final BetterHudDiagnostic diagnostic = new BetterHudDiagnostic("compass pointers");
    private final ArrayDeque<Source> queue = new ArrayDeque<>();
    private int active;

    BetterHudPointers(Executor executor, PluginLogger logger) {
        this.executor = executor;
        this.logger = logger;
    }

    Snapshot newSnapshot() {
        return new Snapshot();
    }

    private synchronized void enqueue(Source source) {
        if (this.queue.size() == MAX_PENDING) {
            return;
        }
        source.pending = true;
        this.queue.addLast(source);
        if (this.active < MAX_WORKERS) {
            this.active++;
            this.executor.execute(this::drain);
        }
    }

    @Nullable
    private synchronized Source next() {
        Source source = this.queue.pollFirst();
        if (source == null) {
            this.active--;
        }
        return source;
    }

    private void drain() {
        Source source;
        while ((source = this.next()) != null) {
            try {
                source.capture();
            } catch (RuntimeException failure) {
                this.diagnostic.report(this.logger, failure);
            } finally {
                source.pending = false;
            }
        }
    }

    final class Snapshot {
        private final long interval = Math.ceilDiv(REFRESH_TICKS, Math.max(1, BetterHudConfig.tickSpeed()));
        private Source source;
        private long last;

        void request(Set<PointedLocation> points, WorldWrapper world, long tick) {
            if (this.source == null || this.source.points != points || !world.equals(this.source.world)) {
                // 切换世界或数据源后，旧任务只能更新旧对象。
                this.source = new Source(points, world);
            } else if (this.source.pending || (tick >= this.last && tick - this.last < this.interval)) {
                return;
            }
            this.last = tick;
            BetterHudPointers.this.enqueue(this.source);
        }

        PointedLocation[] current(WorldWrapper world) {
            return this.source != null && world.equals(this.source.world) ? this.source.targets : EMPTY;
        }
    }

    private static final class Source {
        private final Set<PointedLocation> points;
        private final WorldWrapper world;
        private volatile boolean pending;
        private volatile PointedLocation[] targets = EMPTY;

        private Source(Set<PointedLocation> points, WorldWrapper world) {
            this.points = points;
            this.world = world;
        }

        private void capture() {
            // BetterHud 持有该锁调用外部位置提供器。仅后台线程可等待，且不持有队列锁。
            synchronized (this.points) {
                this.targets = this.collect();
            }
        }

        private PointedLocation[] collect() {
            if (this.points.isEmpty()) {
                return EMPTY;
            }
            PointedLocation[] previous = this.targets;
            PointedLocation[] result = previous;
            int size = 0;
            for (PointedLocation point : this.points) {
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
                    result = Arrays.copyOf(previous, Math.min(this.points.size(), BetterHudFrame.MAX_SLOTS));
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
