package net.momirealms.craftengine.bedrock.geyser.pack;

import net.momirealms.craftengine.bedrock.AtomicFile;
import net.momirealms.craftengine.bedrock.geyser.locale.GeyserTranslationManager;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;

public final class GeyserSkullOptimizer {
    private static final int INDEX_VERSION = 2;
    private final Map<String, Stamp> stamps = new TreeMap<>();
    private boolean rebuildPack;
    private boolean warned;

    private GeyserSkullOptimizer() {
    }

    public static void optimize(Map<String, Path> skins, Path index, Path skullPack) {
        GeyserSkullOptimizer optimizer = new GeyserSkullOptimizer();
        optimizer.read(index);
        boolean changed = optimizer.stamps.keySet().retainAll(skins.keySet());
        for (Map.Entry<String, Path> entry : skins.entrySet()) {
            Path file = entry.getValue();
            try {
                changed |= optimizer.optimize(entry.getKey(), file);
            } catch (IOException exception) {
                optimizer.warn(file, exception);
            }
        }
        // Geyser 只按皮肤哈希列表复用资源包。删除失败时保留标记，下次启动重试。
        if (optimizer.rebuildPack) {
            try {
                Files.deleteIfExists(skullPack);
                optimizer.rebuildPack = false;
                changed = true;
            } catch (IOException exception) {
                optimizer.warn(skullPack, exception);
            }
        }
        if (changed) {
            try {
                AtomicFile.write(index, optimizer::write);
            } catch (IOException exception) {
                optimizer.warn(index, exception);
            }
        }
    }

    private boolean optimize(String hash, Path file) throws IOException {
        Stamp stamp = Stamp.read(file);
        if (stamp.equals(this.stamps.get(hash))) {
            return false;
        }
        byte[] original = Files.readAllBytes(file);
        byte[] optimized = GeyserHeadTextures.optimize(original);
        if (optimized.length < original.length) {
            AtomicFile.write(file, output -> output.write(optimized));
            this.rebuildPack = true;
            stamp = Stamp.read(file);
        }
        this.stamps.put(hash, stamp);
        return true;
    }

    private void read(Path index) {
        if (Files.notExists(index)) {
            return;
        }
        try (DataInputStream input = new DataInputStream(new BufferedInputStream(Files.newInputStream(index)))) {
            if (input.readInt() != INDEX_VERSION) {
                return;
            }
            for (int remaining = input.readInt(); remaining > 0; remaining--) {
                this.stamps.put(input.readUTF(), new Stamp(input.readLong(), input.readLong()));
            }
            this.rebuildPack = input.readBoolean();
        } catch (IOException exception) {
            this.stamps.clear();
            this.warn(index, exception);
        }
    }

    private void write(OutputStream stream) throws IOException {
        DataOutputStream output = new DataOutputStream(new BufferedOutputStream(stream));
        output.writeInt(INDEX_VERSION);
        output.writeInt(this.stamps.size());
        for (Map.Entry<String, Stamp> entry : this.stamps.entrySet()) {
            output.writeUTF(entry.getKey());
            output.writeLong(entry.getValue().size());
            output.writeLong(entry.getValue().modified());
        }
        output.writeBoolean(this.rebuildPack);
        output.flush();
    }

    private void warn(Path file, IOException exception) {
        if (!this.warned) {
            this.warned = true;
            GeyserTranslationManager.warn("extension.head_cache_failed", exception, file);
        }
    }

    private record Stamp(long size, long modified) {
        static Stamp read(Path file) throws IOException {
            BasicFileAttributes attributes = Files.readAttributes(file, BasicFileAttributes.class);
            return new Stamp(attributes.size(), attributes.lastModifiedTime().to(TimeUnit.NANOSECONDS));
        }
    }
}
