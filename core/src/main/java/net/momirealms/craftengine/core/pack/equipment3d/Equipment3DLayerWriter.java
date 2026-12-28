package net.momirealms.craftengine.core.pack.equipment3d;

import com.google.common.util.concurrent.Uninterruptibles;
import net.momirealms.craftengine.core.util.PngOptimizer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.concurrent.*;

final class Equipment3DLayerWriter implements AutoCloseable {
    private static final int WORKERS = Math.clamp(Runtime.getRuntime().availableProcessors() - 1, 1, 4);
    private static final int QUEUED_PIXELS = 1024 * 1024;
    private final ArrayDeque<Pending> pending = new ArrayDeque<>();
    private final ThreadLocal<PngOptimizer.ArgbWriter> encoders = new ThreadLocal<>();
    private final ExecutorService executor;
    private int queuedPixels;

    Equipment3DLayerWriter() {
        ThreadFactory factory = Thread.ofPlatform().name("craftengine-equipment-png-", 0).daemon().factory();
        this.executor = Executors.newFixedThreadPool(WORKERS, task -> factory.newThread(() -> {
            try (PngOptimizer.ArgbWriter writer = new PngOptimizer.ArgbWriter()) {
                this.encoders.set(writer);
                task.run();
            } finally {
                this.encoders.remove();
            }
        }));
    }

    void write(Path file, Equipment3DImage image) throws IOException {
        int count = image.pixels().length;
        // A large animation must not grow the reusable buffers of every worker.
        if (count > QUEUED_PIXELS / WORKERS) {
            this.flush();
            try (PngOptimizer.ArgbWriter writer = new PngOptimizer.ArgbWriter()) {
                Files.write(file, image.encode(writer));
            }
            return;
        }
        if (this.pending.size() >= WORKERS * 4 || count > QUEUED_PIXELS - this.queuedPixels) {
            this.flush();
        }
        Future<byte[]> future = this.executor.submit(() -> image.encode(this.encoders.get()));
        this.pending.addLast(new Pending(file, future));
        this.queuedPixels += count;
    }

    void flush() throws IOException {
        // Only the generator thread touches the pack, in the original layer order.
        try {
            while (!this.pending.isEmpty()) {
                Pending layer = this.pending.removeFirst();
                Files.write(layer.file, Uninterruptibles.getUninterruptibly(layer.png));
            }
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw cause instanceof IOException io ? io : new IOException(cause);
        } finally {
            this.discard();
        }
    }

    private void discard() {
        while (!this.pending.isEmpty()) {
            this.pending.removeFirst().png.cancel(false);
        }
        this.queuedPixels = 0;
    }

    @Override
    public void close() {
        this.discard();
        this.executor.close();
    }

    private record Pending(Path file, Future<byte[]> png) {
    }
}
