package net.momirealms.craftengine.core.pack.equipment3d;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.google.common.hash.HashCode;
import org.jetbrains.annotations.Nullable;

public final class Equipment3DImageCache {
    private static final int MAXIMUM_BYTES = 16 * 1024 * 1024;
    private final Cache<HashCode, byte[]> images = Caffeine.newBuilder()
            .maximumWeight(MAXIMUM_BYTES)
            .weigher((HashCode key, byte[] png) -> 160 + png.length)
            .build();

    @Nullable
    byte[] get(HashCode key) {
        return this.images.getIfPresent(key);
    }

    void put(HashCode key, byte[] png) {
        if (png.length < MAXIMUM_BYTES) {
            this.images.put(key, png);
        }
    }
}
