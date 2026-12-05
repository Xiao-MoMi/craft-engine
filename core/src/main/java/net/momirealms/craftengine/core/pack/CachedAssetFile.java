package net.momirealms.craftengine.core.pack;

import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;

public final class CachedAssetFile {
    private final byte[] data;
    private final long lastModified;
    private final long size;
    private final Path sourceRoot;
    private final String sourceName;
    private final String relativePath;

    public CachedAssetFile(byte[] data, long lastModified, long size) {
        this(data, lastModified, size, null, null, null);
    }

    CachedAssetFile(byte[] data, long lastModified, long size, Path sourceRoot, String sourceName, String relativePath) {
        this.data = data;
        this.lastModified = lastModified;
        this.size = size;
        this.sourceRoot = sourceRoot;
        this.sourceName = sourceName;
        this.relativePath = relativePath;
    }

    @Nullable
    String relativePath(Path root, Path file) {
        // Windows Path.equals also matches case-only renames; ZIP entry names preserve case.
        if (root.equals(this.sourceRoot) && file.toString().equals(this.sourceName)) {
            return this.relativePath;
        }
        return null;
    }

    public byte[] data() {
        return data;
    }

    public long lastModified() {
        return lastModified;
    }

    public long size() {
        return size;
    }
}
