package net.momirealms.craftengine.core.pack.equipment3d;

import com.google.common.hash.HashCode;
import com.google.common.hash.Hasher;
import com.google.common.hash.Hashing;
import com.google.common.util.concurrent.Uninterruptibles;
import net.momirealms.craftengine.core.util.PngOptimizer;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;

final class Equipment3DLayerWriter implements AutoCloseable {
    private static final int WORKERS = Math.clamp(Runtime.getRuntime().availableProcessors() - 1, 1, 4);
    private static final int QUEUED_PIXELS = 1024 * 1024;
    private final Equipment3DImageCache cache;
    private final Map<Path, HashCode> generated;
    private final byte[] buffer = new byte[8192];
    private final IntBuffer pixels = ByteBuffer.wrap(this.buffer).asIntBuffer();
    private final ArrayDeque<Pending> pending = new ArrayDeque<>();
    private final ThreadLocal<PngOptimizer.ArgbWriter> encoders = new ThreadLocal<>();
    private final ExecutorService executor;
    private int queuedPixels;

    Equipment3DLayerWriter(Equipment3DImageCache cache, @Nullable Map<Path, HashCode> generated) {
        this.cache = cache;
        this.generated = generated;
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
        HashCode key = this.key(image);
        byte[] cached = this.cache.get(key);
        if (cached != null) {
            this.flush();
            this.publish(file, cached);
            return;
        }
        int count = image.pixels().length;
        // A large animation must not grow the reusable buffers of every worker.
        if (count > QUEUED_PIXELS / WORKERS) {
            this.flush();
            try (PngOptimizer.ArgbWriter writer = new PngOptimizer.ArgbWriter()) {
                this.store(file, key, image.encode(writer));
            }
            return;
        }
        if (this.pending.size() >= WORKERS * 4 || count > QUEUED_PIXELS - this.queuedPixels) {
            this.flush();
        }
        Future<byte[]> future = this.executor.submit(() -> image.encode(this.encoders.get()));
        this.pending.addLast(new Pending(file, key, future));
        this.queuedPixels += count;
    }

    private HashCode key(Equipment3DImage image) {
        Hasher digest = Hashing.sha256().newHasher().putInt(image.width()).putInt(image.height());
        int[] source = image.pixels();
        for (int offset = 0; offset < source.length; ) {
            int count = Math.min(this.pixels.capacity(), source.length - offset);
            this.pixels.clear().put(source, offset, count);
            digest.putBytes(this.buffer, 0, count * Integer.BYTES);
            offset += count;
        }
        return digest.hash();
    }

    void flush() throws IOException {
        // Only the generator thread touches the pack, in the original layer order.
        try {
            while (!this.pending.isEmpty()) {
                Pending layer = this.pending.removeFirst();
                this.store(layer.file, layer.key, Uninterruptibles.getUninterruptibly(layer.png));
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

    private void store(Path file, HashCode key, byte[] png) throws IOException {
        this.publish(file, png);
        this.cache.put(key, png);
    }

    private void publish(Path file, byte[] png) throws IOException {
        Files.write(file, png);
        if (this.generated != null) {
            this.generated.put(file, Hashing.sha256().hashBytes(png));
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

    private record Pending(Path file, HashCode key, Future<byte[]> png) {
    }
}
