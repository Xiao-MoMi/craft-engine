package net.momirealms.craftengine.bedrock.geyser.pack;

import com.google.gson.JsonObject;
import net.momirealms.craftengine.bedrock.geyser.pack.GeyserModelHeadLoader.Skin;
import org.geysermc.geyser.registry.type.CustomSkull;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;

import static net.momirealms.craftengine.bedrock.BedrockPackLayout.*;
import static net.momirealms.craftengine.bedrock.geyser.pack.GeyserExtensionData.requireField;

public final class GeyserHeadModels {
    private static final String VIEWER_TEXTURE = "ce_head_viewer";
    private final Map<String, Set<String>> modelsByBlock = new HashMap<>();
    private final Map<String, List<BlockSkin>> skinsByModel = new HashMap<>();
    private final Map<String, Map<String, String>> heldTextures = new HashMap<>();
    private final Map<String, String> displayModels = new HashMap<>();
    private final Map<String, Integer> displaySkins = new HashMap<>();
    private final List<String> displayTextures = new ArrayList<>();
    private final Map<String, String> viewerBlocks = new HashMap<>();
    private final Map<String, Map<String, String>> collectedBlocks = new LinkedHashMap<>();
    private final Map<String, MaterialSource> sources = new HashMap<>();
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

    public Map<String, MaterialSource> sources() {
        return this.sources;
    }

    public enum MaterialSource {
        GEYSER, SHARED, UNAVAILABLE
    }

    void add(JsonObject variant) {
        if (variant.has(DISPLAY_HEAD_MODEL)) {
            this.displayModels.put(variant.get(BEDROCK_IDENTIFIER).getAsString(), variant.get(DISPLAY_HEAD_MODEL).getAsString());
        }
        if (variant.has(HELD_HEAD_MODEL)) {
            this.heldTextures.computeIfAbsent(variant.get(HELD_HEAD_MODEL).getAsString(), ignored -> new LinkedHashMap<>());
        }
        if (variant.has(HEAD_MODEL)) {
            String block = variant.getAsJsonObject(RESOURCES).get(DISPLAY_BLOCK).getAsString();
            this.modelsByBlock.computeIfAbsent(block, ignored -> new LinkedHashSet<>()).add(variant.get(HEAD_MODEL).getAsString());
        }
    }

    public Map<String, byte[]> textures() {
        return this.textures;
    }

    public Map<String, String> heldTextures(String model) {
        return this.heldTextures.get(model);
    }

    public Map<String, String> displayModels() {
        return this.displayModels;
    }

    public Map<String, Integer> displaySkins() {
        return this.displaySkins;
    }

    void prepareDisplayHeads(JsonObject entity, JsonObject controllers) {
        GeyserDisplayHeadPack.write(entity, controllers, this.displayTextures, this.textures);
    }

    public void prepare(Map<String, Set<String>> modelsByHash, Set<String> skullSkinHashes, Map<String, CustomSkull> skulls, Map<String, Path> skullFiles, @Nullable Path cacheDirectory) {
        if (cacheDirectory != null) {
            this.cache = new GeyserModelHeadCache(cacheDirectory);
        }
        if (this.modelsByBlock.isEmpty() && this.heldTextures.isEmpty() && this.displayModels.isEmpty()) {
            return;
        }
        Set<String> blocks = new HashSet<>();
        this.modelsByBlock.values().forEach(blocks::addAll);
        Set<String> displays = new HashSet<>(this.displayModels.values());
        Set<String> enabled = new HashSet<>(this.heldTextures.keySet());
        enabled.addAll(displays);
        enabled.addAll(blocks);
        GeyserModelHeadLoader loader = new GeyserModelHeadLoader(this.cache, GeyserHeadTextures::collected);
        JsonObject data = new JsonObject();
        int nextTexture = 0;
        for (Skin skin : loader.load(modelsByHash, enabled, skullSkinHashes, skulls, skullFiles)) {
            this.sources.put(skin.hash(), skin.source());
            if (skin.source() == MaterialSource.UNAVAILABLE) {
                continue;
            }
            // 加载结果已按哈希排序。只有公共包自带的贴图使用短名，缓存和皮肤匹配仍使用原哈希。
            String path;
            String textureKey;
            if (skin.source() == MaterialSource.SHARED) {
                String name = "s" + Integer.toString(nextTexture++, 36);
                path = HEAD_TEXTURES + '/' + name;
                textureKey = "ce_head_" + name;
                this.textures.put(path + ".png", skin.png());
            } else {
                path = "textures/blocks/" + skin.hash().substring(0, Math.min(32, skin.hash().length()));
                textureKey = skin.geyserTexture();
            }
            BlockSkin block = null;
            boolean display = false;
            for (String model : modelsByHash.get(skin.hash())) {
                if (blocks.contains(model)) {
                    if (block == null) {
                        block = new BlockSkin(skin.hash(), textureKey);
                        if (skin.source() == MaterialSource.SHARED) {
                            texture(data, textureKey, path);
                        }
                    }
                    this.skinsByModel.computeIfAbsent(model, ignored -> new ArrayList<>()).add(block);
                }
                Map<String, String> held = this.heldTextures.get(model);
                if (held != null) {
                    held.put(skin.hash(), path);
                }
                display |= displays.contains(model);
            }
            if (display) {
                // 0 使用 Steve，1 使用查看者贴图，同一皮肤的多个模型共用一个序号。
                this.displayTextures.add(path);
                this.displaySkins.put(skin.hash(), this.displayTextures.size() + 1);
            }
        }
        if (!blocks.isEmpty()) {
            texture(data, VIEWER_TEXTURE, VIEWER_HEAD_TEXTURE);
            JsonObject atlas = new JsonObject();
            atlas.addProperty("resource_pack_name", "craftengine");
            atlas.addProperty("texture_name", "atlas.terrain");
            atlas.add("texture_data", data);
            this.textures.put(TERRAIN_TEXTURE_ATLAS, atlas.toString().getBytes(StandardCharsets.UTF_8));
        }
    }

    public void cleanCache() {
        if (this.cache != null) {
            this.cache.prune();
        }
    }

    private static void texture(JsonObject data, String id, String path) {
        JsonObject value = new JsonObject();
        value.addProperty("textures", path);
        data.add(id, value);
    }

    public void register(JsonObject display, Consumer<JsonObject> register) {
        String block = display.get(NAME).getAsString();
        Set<String> models = this.modelsByBlock.get(block);
        if (models == null) {
            return;
        }
        String slot = requireField(display, HEAD_MATERIAL).getAsString();
        requireField(display.getAsJsonObject(MATERIALS), slot);
        // 独立模型与 CMD 分支可共用同一几何。每种贴图只注册一次，匹配仍按各自物品 ID。
        String viewer = this.register(display, slot, VIEWER_TEXTURE, register);
        Map<String, String> registered = new HashMap<>();
        for (String model : models) {
            String key = key(model, block);
            this.viewerBlocks.put(key, viewer);
            List<BlockSkin> skins = this.skinsByModel.get(model);
            if (skins != null) {
                Map<String, String> blocks = LinkedHashMap.newLinkedHashMap(skins.size());
                for (BlockSkin skin : skins) {
                    String name = registered.computeIfAbsent(skin.texture(), texture -> this.register(display, slot, texture, register));
                    blocks.put(skin.hash(), name);
                }
                this.collectedBlocks.put(key, blocks);
            }
        }
    }

    private String register(JsonObject display, String slot, String texture, Consumer<JsonObject> register) {
        JsonObject head = display.deepCopy();
        String name = PATH_PREFIX + "head_" + this.nextBlock++;
        head.addProperty(NAME, name);
        head.getAsJsonObject(MATERIALS).addProperty(slot, texture);
        register.accept(head);
        return name;
    }

    private record BlockSkin(String hash, String texture) {
    }
}
