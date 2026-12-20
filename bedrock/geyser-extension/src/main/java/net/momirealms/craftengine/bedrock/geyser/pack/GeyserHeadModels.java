package net.momirealms.craftengine.bedrock.geyser.pack;

import com.google.gson.JsonObject;
import net.momirealms.craftengine.bedrock.geyser.locale.GeyserTranslationManager;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;

import static net.momirealms.craftengine.bedrock.BedrockPackLayout.*;

public final class GeyserHeadModels {
    private final Map<String, Set<String>> modelsByBlock = new HashMap<>();
    private final Map<String, Set<String>> skinsByModel = new HashMap<>();
    private final Map<String, String> viewerBlocks = new HashMap<>();
    private final Map<String, Map<String, String>> collectedBlocks = new LinkedHashMap<>();
    private final Map<String, byte[]> textures = new LinkedHashMap<>();
    private GeyserModelHeadCache cache;
    private int nextBlock;

    public static String key(JsonObject variant) {
        return key(variant.get(HEAD_MODEL).getAsString(), variant.getAsJsonObject(RESOURCES).get(DISPLAY_BLOCK).getAsString());
    }

    private static String key(String model, String block) {
        return model + '/' + block;
    }

    @Nullable
    public String viewerBlock(String key) {
        return this.viewerBlocks.get(key);
    }

    public Map<String, Map<String, String>> collectedBlocks() {
        return this.collectedBlocks;
    }

    void add(JsonObject variant) {
        if (variant.has(HEAD_MODEL)) {
            String block = variant.getAsJsonObject(RESOURCES).get(DISPLAY_BLOCK).getAsString();
            this.modelsByBlock.computeIfAbsent(block, ignored -> new LinkedHashSet<>()).add(variant.get(HEAD_MODEL).getAsString());
        }
    }

    public Map<String, byte[]> textures() {
        return this.textures;
    }

    public void prepare(Map<String, Set<String>> modelsByHash, Set<String> skullSkinHashes, Map<String, Path> skulls, @Nullable Path cacheDirectory) {
        if (cacheDirectory != null) {
            this.cache = new GeyserModelHeadCache(cacheDirectory);
        }
        if (this.modelsByBlock.isEmpty()) {
            return;
        }
        Set<String> enabled = new HashSet<>();
        this.modelsByBlock.values().forEach(enabled::addAll);
        JsonObject atlas = new JsonObject();
        JsonObject data = new JsonObject();
        atlas.addProperty("resource_pack_name", "craftengine");
        atlas.addProperty("texture_name", "atlas.terrain");
        atlas.add("texture_data", data);
        texture(data, "viewer", VIEWER_HEAD_TEXTURE);
        for (Map.Entry<String, Set<String>> entry : new TreeMap<>(modelsByHash).entrySet()) {
            if (Collections.disjoint(enabled, entry.getValue())) {
                continue;
            }
            String hash = entry.getKey();
            Path cached = skulls.get(hash);
            // 普通头颅和固定皮肤已由 Geyser 下载，失败时不要在启动期间重复请求。
            if (cached == null && skullSkinHashes.contains(hash)) {
                continue;
            }
            String path = HEAD_TEXTURES + '/' + hash;
            try {
                byte[] png = cached == null && this.cache != null ? this.cache.load(hash) : GeyserHeadTextures.collected(hash, cached);
                this.textures.put(path + ".png", png);
            } catch (IOException | IllegalArgumentException | IllegalStateException exception) {
                GeyserTranslationManager.warn("extension.head_texture_failed", exception, hash);
                continue;
            }
            texture(data, hash, path);
            for (String model : entry.getValue()) {
                if (enabled.contains(model)) {
                    this.skinsByModel.computeIfAbsent(model, ignored -> new LinkedHashSet<>()).add(hash);
                }
            }
        }
        this.textures.put(TERRAIN_TEXTURE_ATLAS, atlas.toString().getBytes(StandardCharsets.UTF_8));
    }

    public void cleanCache() {
        if (this.cache != null) {
            this.cache.prune();
        }
    }

    private static void texture(JsonObject data, String id, String path) {
        JsonObject value = new JsonObject();
        value.addProperty("textures", path);
        data.add("ce_head_" + id, value);
    }

    public void register(JsonObject display, Consumer<JsonObject> register) {
        String block = display.get(NAME).getAsString();
        Set<String> models = this.modelsByBlock.get(block);
        if (models == null) {
            return;
        }
        // 独立模型与 CMD 分支可共用同一几何。每种贴图只注册一次，匹配仍按各自物品 ID。
        String viewer = this.register(display, "ce_head_viewer", register);
        Map<String, String> registered = new HashMap<>();
        for (String model : models) {
            String key = key(model, block);
            this.viewerBlocks.put(key, viewer);
            Set<String> skins = this.skinsByModel.get(model);
            if (skins != null) {
                Map<String, String> blocks = LinkedHashMap.newLinkedHashMap(skins.size());
                for (String hash : skins) {
                    String name = registered.computeIfAbsent(hash, id -> this.register(display, "ce_head_" + id, register));
                    blocks.put(hash, name);
                }
                this.collectedBlocks.put(key, blocks);
            }
        }
    }

    private String register(JsonObject display, String texture, Consumer<JsonObject> register) {
        JsonObject head = display.deepCopy();
        String name = PATH_PREFIX + "head_" + this.nextBlock++;
        head.addProperty(NAME, name);
        head.getAsJsonObject(MATERIALS).addProperty("layer0", texture);
        register.accept(head);
        return name;
    }
}
