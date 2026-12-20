package net.momirealms.craftengine.bedrock.geyser.pack;

import net.momirealms.craftengine.bedrock.geyser.locale.GeyserTranslationManager;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class GeyserModelHeadLoader {
    private static final int DOWNLOAD_CONCURRENCY = 4;
    private final @Nullable GeyserModelHeadCache cache;
    private final TextureSource source;

    GeyserModelHeadLoader(@Nullable GeyserModelHeadCache cache, TextureSource source) {
        this.cache = cache;
        this.source = source;
    }

    Map<String, byte[]> load(Map<String, Set<String>> modelsByHash, Set<String> enabled, Set<String> skullSkinHashes, Map<String, Path> skulls) {
        Map<String, byte[]> images = new TreeMap<>();
        List<String> missing = new ArrayList<>();
        for (Map.Entry<String, Set<String>> entry : modelsByHash.entrySet()) {
            if (Collections.disjoint(enabled, entry.getValue())) {
                continue;
            }
            String hash = entry.getKey();
            Path skull = skulls.get(hash);
            byte[] png = skull == null ? null : this.texture(hash, skull);
            // Geyser 成功提供贴图后才淘汰旧的模型缓存，失败时复用旧图，不重复请求。
            if (png == null && this.cache != null) {
                this.cache.retain(hash);
                png = this.cache.read(hash);
            }
            if (png != null) {
                images.put(hash, png);
            } else if (!skullSkinHashes.contains(hash)) {
                missing.add(hash);
            }
        }
        if (!missing.isEmpty()) {
            this.download(missing, images);
        }
        return images;
    }

    private void download(List<String> missing, Map<String, byte[]> images) {
        List<CompletableFuture<byte[]>> downloads = new ArrayList<>(missing.size());
        try (ExecutorService workers = Executors.newFixedThreadPool(DOWNLOAD_CONCURRENCY, Thread.ofVirtual().name("craft-engine-model-head-worker-", 0).factory())) {
            for (String hash : missing) {
                downloads.add(CompletableFuture.supplyAsync(() -> this.texture(hash, null), workers));
            }
            for (int i = 0; i < downloads.size(); i++) {
                byte[] png = downloads.get(i).join();
                if (png == null) {
                    continue;
                }
                String hash = missing.get(i);
                images.put(hash, png);
                if (this.cache != null) {
                    this.cache.write(hash, png);
                }
            }
        }
    }

    @Nullable
    private byte[] texture(String hash, @Nullable Path skull) {
        try {
            return this.source.load(hash, skull);
        } catch (IOException | IllegalArgumentException | IllegalStateException exception) {
            GeyserTranslationManager.warn("extension.head_texture_failed", exception, hash);
            return null;
        }
    }

    @FunctionalInterface
    interface TextureSource {
        byte[] load(String hash, @Nullable Path skull) throws IOException;
    }
}
