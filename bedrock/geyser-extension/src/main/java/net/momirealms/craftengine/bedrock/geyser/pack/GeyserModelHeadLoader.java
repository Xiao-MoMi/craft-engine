package net.momirealms.craftengine.bedrock.geyser.pack;

import net.momirealms.craftengine.bedrock.geyser.locale.GeyserTranslationManager;
import net.momirealms.craftengine.bedrock.geyser.pack.GeyserHeadModels.MaterialSource;
import org.geysermc.geyser.registry.type.CustomSkull;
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

    List<Skin> load(Map<String, Set<String>> modelsByHash, Set<String> enabled, Set<String> skullSkinHashes, Map<String, CustomSkull> skulls, Map<String, Path> skullFiles) {
        List<Skin> skins = new ArrayList<>(modelsByHash.size());
        List<String> missing = new ArrayList<>();
        for (Map.Entry<String, Set<String>> entry : modelsByHash.entrySet()) {
            if (Collections.disjoint(enabled, entry.getValue())) {
                continue;
            }
            String hash = entry.getKey();
            CustomSkull skull = skulls.get(hash);
            if (skull != null && GeyserModelHeadCache.readPng(skullFiles.get(hash)) != null) {
                String texture = skull.getCustomBlockData().components().materialInstances().get("*").texture();
                skins.add(new Skin(hash, MaterialSource.GEYSER, texture, null));
                continue;
            }
            // Geyser 已尝试注册的头颅只回退到本地缓存，避免重复请求。
            byte[] png = this.cache == null ? null : this.cache.read(hash);
            if (png != null) {
                skins.add(new Skin(hash, png));
            } else if (skull != null) {
                skins.add(new Skin(hash, MaterialSource.UNAVAILABLE, null, null));
            } else if (!skullSkinHashes.contains(hash)) {
                missing.add(hash);
            }
        }
        if (!missing.isEmpty()) {
            this.download(missing, skins);
        }
        skins.sort(Comparator.comparing(Skin::hash));
        return skins;
    }

    private void download(List<String> missing, List<Skin> skins) {
        List<CompletableFuture<byte[]>> downloads = new ArrayList<>(missing.size());
        try (ExecutorService workers = Executors.newFixedThreadPool(DOWNLOAD_CONCURRENCY, Thread.ofVirtual().name("craft-engine-model-head-worker-", 0).factory())) {
            for (String hash : missing) {
                downloads.add(CompletableFuture.supplyAsync(() -> this.texture(hash), workers));
            }
            for (int i = 0; i < downloads.size(); i++) {
                byte[] png = downloads.get(i).join();
                if (png == null) {
                    continue;
                }
                String hash = missing.get(i);
                skins.add(new Skin(hash, png));
                if (this.cache != null) {
                    this.cache.write(hash, png);
                }
            }
        }
    }

    @Nullable
    private byte[] texture(String hash) {
        try {
            return this.source.load(hash);
        } catch (IOException | IllegalArgumentException | IllegalStateException exception) {
            GeyserTranslationManager.warn("extension.head_texture_failed", exception, hash);
            return null;
        }
    }

    record Skin(String hash, MaterialSource source, @Nullable String texture, byte @Nullable [] png) {
        Skin(String hash, byte[] png) {
            this(hash, MaterialSource.SHARED, "ce_head_" + hash, png);
        }
    }

    @FunctionalInterface
    interface TextureSource {
        byte[] load(String hash) throws IOException;
    }
}
