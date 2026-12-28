package net.momirealms.craftengine.core.pack.bedrock.gui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.bedrock.BedrockPackLayout;
import net.momirealms.craftengine.bedrock.text.BedrockTooltip;
import net.momirealms.craftengine.core.pack.Identifier;
import net.momirealms.craftengine.core.pack.bedrock.JavaResourcePack;
import net.momirealms.craftengine.core.pack.bedrock.texture.JavaTextureAnimation;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.ClientPngReader;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.ImageUtils;
import net.momirealms.craftengine.core.util.MinecraftVersion;
import org.jetbrains.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

record BedrockTooltipTextures(int styleCount, @Nullable String fallbackId) {
    private static final String DEFAULT_BACKGROUND = "assets/minecraft/textures/gui/sprites/tooltip/background.png";
    private static final String DEFAULT_FRAME = "assets/minecraft/textures/gui/sprites/tooltip/frame.png";
    private static final Sprite TRANSPARENT = new Sprite(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB), definition(1, 1, null));

    static BedrockTooltipTextures write(JavaResourcePack resources, Path pack, Path data, boolean tooltipLayers) throws IOException {
        JsonObject styles = new JsonObject();
        for (Map.Entry<String, String> entry : resources.customTooltipStyles().entrySet()) {
            if (styles.size() == BedrockTooltip.MAX_STYLES - (tooltipLayers ? 1 : 0)) {
                CraftEngine.instance().logger().warn("Skipping remaining Bedrock tooltip styles after reaching the limit of " + styles.size());
                break;
            }
            String style = entry.getKey();
            Sprite background;
            Sprite frame;
            try {
                if (!Identifier.isValid(style) || style.endsWith(":") || style.endsWith("/")) {
                    throw new IOException("Invalid tooltip style identifier");
                }
                background = read(resources, entry.getValue() + "_background.png");
                frame = read(resources, entry.getValue() + "_frame.png");
            } catch (IOException | RuntimeException exception) {
                CraftEngine.instance().logger().warn("Skipping Bedrock tooltip style " + style + ". " + exception.getMessage());
                continue;
            }
            int index = styles.size() + 1;
            String id = BedrockTooltip.id(index);
            background.write(pack, BedrockTooltip.BACKGROUND + id);
            frame.write(pack, BedrockTooltip.FRAME + id);
            styles.addProperty(style, index);
        }
        String fallbackId = writeDefault(resources, pack, styles, tooltipLayers);
        if (!styles.isEmpty()) {
            Path file = data.resolve(BedrockPackLayout.TOOLTIP_STYLES);
            Files.createDirectories(file.getParent());
            GsonHelper.writeJsonFile(styles, file);
        }
        return new BedrockTooltipTextures(styles.size(), fallbackId);
    }

    @Nullable
    private static String writeDefault(JavaResourcePack resources, Path pack, JsonObject styles, boolean tooltipLayers) throws IOException {
        boolean override = resources.hasCustomResource(DEFAULT_BACKGROUND) || resources.hasCustomResource(DEFAULT_FRAME);
        if (!tooltipLayers && !override) {
            return null;
        }
        Sprite background;
        Sprite frame;
        try {
            background = read(resources, DEFAULT_BACKGROUND);
            frame = read(resources, DEFAULT_FRAME);
        } catch (IOException | RuntimeException exception) {
            if (tooltipLayers) {
                throw exception;
            }
            CraftEngine.instance().logger().warn("Skipping Bedrock default tooltip override. " + exception.getMessage());
            return null;
        }
        if (background == TRANSPARENT) {
            BufferedImage fallback = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
            fallback.setRGB(0, 0, 0xF0100010);
            background = new Sprite(fallback, definition(1, 1, null));
        }
        // 无图层时用 UI 专用的 0000，不占用样式编号，也不让 Geyser 为普通物品处理前缀。
        int index = tooltipLayers ? styles.size() + 1 : 0;
        String id = BedrockTooltip.id(index);
        background.write(pack, BedrockTooltip.BACKGROUND + id);
        frame.write(pack, BedrockTooltip.FRAME + id);
        if (tooltipLayers) {
            styles.addProperty(BedrockTooltip.DEFAULT_STYLE, index);
        }
        return override ? id : null;
    }

    private static Sprite read(JavaResourcePack resources, String path) throws IOException {
        try (InputStream input = resources.openResource(path)) {
            if (input == null) {
                return TRANSPARENT;
            }
            JsonObject metadata = resources.readResourceMetadata(path);
            if (metadata == null && resources.hasCustomResource(path + ".mcmeta")) {
                throw new IOException("Invalid metadata for " + path);
            }
            BufferedImage sheet = ClientPngReader.read(input);
            if (sheet == null) {
                throw new IOException("Invalid PNG texture " + path);
            }
            BufferedImage image = JavaTextureAnimation.read(sheet, metadata, resources.version().isAtOrAbove(MinecraftVersion.V1_21_11)).image();
            JsonObject gui = metadata == null ? null : metadata.getAsJsonObject("gui");
            return new Sprite(image, definition(image.getWidth(), image.getHeight(), gui == null ? null : gui.getAsJsonObject("scaling")));
        }
    }

    private static JsonObject definition(int width, int height, @Nullable JsonObject scaling) {
        int left = 0;
        int top = 0;
        int right = 0;
        int bottom = 0;
        if (scaling != null) {
            String type = scaling.get("type").getAsString();
            if (type.equals("nine_slice") || type.equals("tile")) {
                width = scaling.get("width").getAsInt();
                height = scaling.get("height").getAsInt();
                if (type.equals("nine_slice")) {
                    JsonElement border = scaling.get("border");
                    if (border instanceof JsonObject sides) {
                        left = sides.get("left").getAsInt();
                        top = sides.get("top").getAsInt();
                        right = sides.get("right").getAsInt();
                        bottom = sides.get("bottom").getAsInt();
                    } else {
                        left = top = right = bottom = border.getAsInt();
                    }
                }
            } else if (!type.equals("stretch")) {
                throw new IllegalArgumentException("Unknown GUI scaling type " + type);
            }
        }
        if (left < 0 || right < 0 || top < 0 || bottom < 0 || (long) left + right >= width || (long) top + bottom >= height) {
            throw new IllegalArgumentException("Invalid tooltip dimensions or borders");
        }
        JsonArray slices = new JsonArray(4);
        slices.add(left);
        slices.add(top);
        slices.add(right);
        slices.add(bottom);
        JsonObject definition = GsonHelper.createObject("base_size", GsonHelper.createArray(width, height));
        definition.add("nineslice_size", slices);
        return definition;
    }

    private record Sprite(BufferedImage image, JsonObject metadata) {
        void write(Path pack, String texture) throws IOException {
            ImageUtils.writePng(this.image, pack.resolve(texture + ".png"));
            GsonHelper.writeJsonFile(this.metadata, pack.resolve(texture + ".json"));
        }
    }
}
