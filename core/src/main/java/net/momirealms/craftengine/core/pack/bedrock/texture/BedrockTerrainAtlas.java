package net.momirealms.craftengine.core.pack.bedrock.texture;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.core.pack.bedrock.item.visual.BedrockItemTextures;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.ImageUtils;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import static net.momirealms.craftengine.bedrock.BedrockPackLayout.*;

public final class BedrockTerrainAtlas {
    private final JsonObject terrain = new JsonObject();
    private final Map<String, JsonObject> flipbooks = new LinkedHashMap<>();

    private final BedrockItemTextures itemTextures;
    private final BedrockFlipbookSettings flipbookSettings;

    public BedrockTerrainAtlas() {
        this(null);
    }

    public BedrockTerrainAtlas(BedrockItemTextures itemTextures) {
        this(itemTextures, BedrockFlipbookSettings.DEFAULT);
    }

    public BedrockTerrainAtlas(BedrockItemTextures itemTextures, BedrockFlipbookSettings settings) {
        this.itemTextures = itemTextures;
        this.flipbookSettings = settings;
    }

    public BedrockFlipbookSettings flipbookSettings() {
        return this.flipbookSettings;
    }

    public void addFallbackFlipbook(JsonObject entry) {
        // 原版转换结果只补充缺项；物品和世界方块已登记的自定义动画优先，发生冲突时保留原条目。
        String key = flipbookKey(entry);
        JsonObject previous = this.flipbooks.putIfAbsent(key, entry);
        if (previous != null && !previous.equals(entry)) {
            CraftEngine.instance().logger().warn("Keeping existing Bedrock flipbook " + key);
        }
    }

    private static String flipbookKey(JsonObject entry) {
        // 未指定 atlas_index 与显式指定 0 指向同一个槽位，必须使用相同的去重键。
        int index = entry.has("atlas_index") ? entry.get("atlas_index").getAsInt() : 0;
        return entry.get("atlas_tile").getAsString() + ':' + Math.max(0, index);
    }

    public void write(TextureData data, int color, String tile, Path root) throws IOException {
        JsonObject texture = new JsonObject();
        texture.addProperty("textures", this.writeTexture(data, color, tile, root));
        this.terrain.add(tile, texture);
    }

    public static void validateAnimation(TextureData data, String texture) {
        if (data.animation() != null) {
            BedrockFlipbookSettings.DEFAULT.layout(data.animation(), texture);
        }
    }

    public void validate(TextureData data, String texture) {
        if (data.animation() != null) {
            this.flipbookSettings.layout(data.animation(), texture);
        }
    }

    private String writeTexture(TextureData data, int color, String tile, Path root) throws IOException {
        String path = "textures/" + tile;
        TextureAnimation animation = data.animation();
        int width = data.image().getWidth();
        int height = data.image().getHeight();
        int size = Math.max(width, height);
        BufferedImage first;
        if (animation == null) {
            if (width == height && this.itemTextures != null) {
                return this.itemTextures.staticPath(data, color);
            }
            BedrockTexture texture = data.staticTexture(color);
            if (width == height) {
                return texture.write(root, path);
            }
            first = texture.image();
        } else {
            BedrockFlipbookSettings.Layout layout = this.flipbookSettings.layout(animation, tile);
            BufferedImage strip = layout.render(animation, color);
            size = layout.frameSize();
            first = strip.getSubimage(0, 0, size, size);
            JsonObject flipbook = new JsonObject();
            TextureAnimation.KeyFrames frames = layout.keys();
            if (frames != null) {
                flipbook.add("frames", frames.sequence(layout.interval()));
            }
            ImageUtils.writePng(strip, root.resolve(path + "_anim.png"));
            flipbook.addProperty("atlas_tile", tile);
            flipbook.addProperty("flipbook_texture", path + "_anim");
            flipbook.addProperty("ticks_per_frame", layout.interval());
            flipbook.addProperty("blend_frames", frames != null && animation.interpolate());
            this.flipbooks.put(flipbookKey(flipbook), flipbook);
            this.flipbookSettings.reportResize(tile, Math.max(width, height), size);
        }
        if (first.getWidth() != size || first.getHeight() != size) {
            BufferedImage padded = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
            padded.setRGB(0, 0, width, height, first.getRGB(0, 0, width, height, null, 0, width), 0, width);
            first = padded;
        }
        if (animation == null && this.itemTextures != null) {
            return this.itemTextures.writePng(first);
        }
        ImageUtils.writePng(first, root.resolve(path + ".png"));
        return path;
    }

    public void finish(Path root) throws IOException {
        if (!this.terrain.isEmpty()) {
            JsonObject atlas = new JsonObject();
            atlas.addProperty("resource_pack_name", NAMESPACE);
            atlas.addProperty("texture_name", "atlas.terrain");
            atlas.addProperty("padding", 8);
            atlas.addProperty("num_mip_levels", 4);
            atlas.add("texture_data", this.terrain);
            Files.createDirectories(root.resolve(TERRAIN_TEXTURE_ATLAS).getParent());
            GsonHelper.writeJsonFile(atlas, root.resolve(TERRAIN_TEXTURE_ATLAS));
        }
        if (!this.terrain.isEmpty() || !this.flipbooks.isEmpty()) {
            JsonArray animations = new JsonArray(this.flipbooks.size());
            this.flipbooks.values().forEach(animations::add);
            Files.createDirectories(root.resolve(FLIPBOOK_TEXTURES).getParent());
            GsonHelper.writeJsonFile(animations, root.resolve(FLIPBOOK_TEXTURES));
        }
    }
}
