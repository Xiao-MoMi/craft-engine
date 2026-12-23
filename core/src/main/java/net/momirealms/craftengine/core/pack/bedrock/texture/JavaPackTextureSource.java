package net.momirealms.craftengine.core.pack.bedrock.texture;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.datafixers.util.Either;
import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import net.momirealms.craftengine.bedrock.BedrockTintSource;
import net.momirealms.craftengine.core.pack.atlas.Atlas;
import net.momirealms.craftengine.core.pack.atlas.UnstitchSource;
import net.momirealms.craftengine.core.pack.bedrock.BedrockInputException;
import net.momirealms.craftengine.core.pack.bedrock.BedrockResourceException;
import net.momirealms.craftengine.core.pack.bedrock.JavaResourcePack;
import net.momirealms.craftengine.core.pack.bedrock.model.BedrockGeneratedGeometry;
import net.momirealms.craftengine.core.pack.bedrock.model.BedrockGeneratedLayerCache;
import net.momirealms.craftengine.core.pack.bedrock.model.JavaModel.Texture;
import net.momirealms.craftengine.core.pack.mcmeta.PackVersion;
import net.momirealms.craftengine.core.pack.model.definition.tint.*;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.locale.TranslationManager;
import net.momirealms.craftengine.core.util.ClientPngReader;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.MinecraftVersion;
import net.momirealms.craftengine.core.util.ResourcePackUtils;
import org.jetbrains.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.*;

import static net.momirealms.craftengine.core.pack.AbstractPackManager.MISSING_NO;

public final class JavaPackTextureSource {
    public static final Integer WHITE = 0xffffff;
    private static final Key ITEMS = Key.minecraft("items");
    private static final Key BLOCKS = Key.minecraft("blocks");
    private final JavaResourcePack pack;
    private final BedrockTextureRescaleSettings rescale;
    private final Map<TextureData, BedrockGeneratedGeometry.Outline> outlines = new IdentityHashMap<>();
    private final BedrockGeneratedLayerCache generatedLayers = new BedrockGeneratedLayerCache();
    private final Map<Key, Atlas> atlases = new HashMap<>();
    private final Map<Key, Map<Texture, TextureData>> textures = new HashMap<>();
    private final Map<Key, Map<Texture, String>> textureFailures = new HashMap<>();
    private final Set<Key> warnedSprites = new HashSet<>();
    private final Map<Key, BufferedImage> spriteSheets = new HashMap<>();
    private final Map<Key, BufferedImage> paletteImages = new HashMap<>();
    private final Map<Key, TextureData> headSkins = new HashMap<>();
    private final PlayerHeadSkins playerHeadSkins = new PlayerHeadSkins();
    private final Map<Key, TextureData> standaloneTextures = new HashMap<>();
    private final Map<Key, TextureData> standaloneModels = new HashMap<>();
    private final Map<TextureData, OriginalTexture> originals = new IdentityHashMap<>();
    private final Map<Key, Map<Key, Int2IntMap>> palettes = new HashMap<>();
    private BufferedImage grassColormap;

    public JavaPackTextureSource(JavaResourcePack pack) {
        this(pack, BedrockTextureRescaleSettings.DISABLED);
    }

    public JavaPackTextureSource(JavaResourcePack pack, BedrockTextureRescaleSettings rescale) {
        this.pack = pack;
        this.rescale = rescale;
    }

    public BedrockTextureRescaleSettings rescale() {
        return this.rescale;
    }

    public TextureData original(TextureData texture) throws IOException {
        OriginalTexture original = this.originals.get(texture);
        return original == null ? texture : original.read();
    }

    private interface OriginalTexture {
        TextureData read() throws IOException;
    }

    public PlayerHeadSkins playerHeadSkins() {
        return this.playerHeadSkins;
    }

    public BedrockGeneratedGeometry.Outline outline(TextureData data) {
        return this.outlines.computeIfAbsent(data, BedrockGeneratedGeometry.Outline::new);
    }

    public void addGeneratedLayer(JsonArray cubes, TextureData data, @Nullable String material, int layer, int textureWidth, int textureHeight, BedrockGeneratedGeometry.EdgeMerging merging) {
        this.generatedLayers.addLayer(cubes, this.outline(data), material, layer, textureWidth, textureHeight, merging);
    }

    public Integer resolveTint(Tint tint) throws IOException {
        if (tint instanceof ConstantTint constant) {
            return rgb(constant.value());
        }
        if (tint instanceof CustomModelDataTint custom) {
            return custom.value() == null ? WHITE : rgb(custom.value());
        }
        if (tint instanceof SimpleDefaultTint component && tintSource(component) != BedrockTintSource.NONE) {
            return component.defaultValue() == null ? WHITE : rgb(component.defaultValue());
        }
        if (tint instanceof GrassTint grass) {
            double temperature = grass.temperature();
            double downfall = grass.downfall();
            if (!(temperature >= 0 && temperature <= 1 && downfall >= 0 && downfall <= 1)) {
                throw new BedrockInputException("Grass tint temperature and downfall must be between 0 and 1");
            }
            if (this.grassColormap == null) {
                String path = "assets/minecraft/textures/colormap/grass.png";
                try (InputStream input = this.pack.openResource(path)) {
                    BufferedImage image = input == null ? null : ClientPngReader.read(input);
                    if (image == null || image.getWidth() != 256 || image.getHeight() != 256) {
                        throw new IOException("Expected a 256x256 grass colormap at " + path);
                    }
                    this.grassColormap = image;
                } catch (IOException exception) {
                    throw new BedrockInputException(exception);
                }
            }
            int x = (int) ((1 - temperature) * 255);
            int y = (int) ((1 - downfall * temperature) * 255);
            return this.grassColormap.getRGB(x, y) & 0xffffff;
        }
        throw new BedrockResourceException.UnsupportedTint(tint.get().get("type").getAsString());
    }

    public static int tintSource(@Nullable Tint tint) {
        if (tint instanceof CustomModelDataTint custom && custom.index() >= 0) {
            return custom.index();
        }
        if (tint instanceof SimpleDefaultTint component && component.type().isMinecraftNamespace()) {
            return switch (component.type().value()) {
                case "dye" -> BedrockTintSource.DYED_COLOR;
                case "firework" -> BedrockTintSource.FIREWORK;
                case "potion" -> BedrockTintSource.POTION;
                default -> BedrockTintSource.NONE;
            };
        }
        return BedrockTintSource.NONE;
    }

    private static int rgb(Either<Integer, List<Float>> color) {
        return color.map(value -> value & 0xffffff, channels ->
                ((int) (channels.get(0) * 255) << 16) | ((int) (channels.get(1) * 255) << 8) | (int) (channels.get(2) * 255));
    }

    public TextureData read(Texture texture, TextureUsage usage) throws IOException {
        if (MISSING_NO.equals(texture.sprite())) {
            return TextureData.MISSING;
        }
        if (texture.standalone()) {
            return this.standaloneModels.computeIfAbsent(texture.sprite(), key -> {
                TextureData data = this.readStandalone(key);
                TextureData scaled = this.rescale.resize(data);
                if (data != scaled && this.rescale.hasExclusions()) {
                    this.originals.put(scaled, () -> data);
                }
                return scaled;
            });
        }
        if (texture.skin()) {
            return this.readHeadSkin(texture.sprite());
        }
        boolean useItemAtlas = usage == TextureUsage.ITEM && this.pack.version().isAtOrAbove(MinecraftVersion.V1_21_11);
        if (useItemAtlas) {
            TextureData data = this.readFromAtlas(texture, ITEMS);
            if (data != null) {
                return data;
            }
        }
        TextureData data = this.readFromAtlas(texture, BLOCKS);
        if (data != null) {
            return data;
        }
        if (this.warnedSprites.add(texture.sprite())) {
            this.warnSpriteFallback(texture, useItemAtlas);
        }
        return TextureData.MISSING;
    }

    private void warnSpriteFallback(Texture texture, boolean useItemAtlas) {
        String itemFailure = useItemAtlas ? this.atlasFailure(texture, ITEMS) : null;
        String blockFailure = this.atlasFailure(texture, BLOCKS);
        String reason;
        if (itemFailure == null && blockFailure == null) {
            reason = TranslationManager.message("resource_pack.bedrock.texture.no_sprite");
        } else if (itemFailure == null) {
            reason = blockFailure;
        } else {
            reason = blockFailure == null ? itemFailure : itemFailure + "; " + blockFailure;
        }
        TranslationManager.warn("resource_pack.bedrock.texture.fallback", texture.sprite().asString(), reason);
    }

    @Nullable
    private String atlasFailure(Texture texture, Key atlas) {
        Map<Texture, String> failures = this.textureFailures.get(atlas);
        return failures == null ? null : failures.get(texture);
    }

    public TextureData readStandalone(Key texture) {
        TextureData cached = this.standaloneTextures.get(texture);
        if (cached != null) {
            return cached;
        }
        String path = ResourcePackUtils.texturePath(texture);
        TextureData data;
        try (InputStream input = this.pack.openResource(path)) {
            BufferedImage image = input == null ? null : ClientPngReader.read(input);
            if (image == null) {
                throw new IOException(input == null ? "Missing texture " + texture : "Invalid PNG texture " + texture);
            }
            data = this.withVanillaReference(texture, this.pack.readResourceMetadata(path), new TextureData(image, null));
            if (this.rescale.excludes(path)) {
                data = data.excludeRescale();
            }
        } catch (IOException | RuntimeException e) {
            TranslationManager.warn("resource_pack.bedrock.texture.fallback", path, e.getLocalizedMessage());
            data = TextureData.MISSING;
        }
        this.standaloneTextures.put(texture, data);
        return data;
    }

    private TextureData withVanillaReference(Key resource, @Nullable JsonObject metadata, TextureData data) {
        String reference = BedrockVanillaTextureReferences.resolve(this.pack, resource, metadata);
        return reference == null ? data : new TextureData(data.image(), data.animation(), reference);
    }

    private TextureData readHeadSkin(Key skin) {
        TextureData cached = this.headSkins.get(skin);
        if (cached != null) {
            return cached;
        }
        String path = ResourcePackUtils.texturePath(skin);
        TextureData data;
        String hash = this.playerHeadSkins.hash(skin);
        try {
            BufferedImage image;
            if (hash != null) {
                image = PlayerHeadSkins.read(CraftEngine.instance().dataFolderPath().resolve("cache").resolve("player_skins"), hash);
            } else {
                try (InputStream input = this.pack.openResource(path)) {
                    image = input == null ? null : ClientPngReader.read(input);
                }
            }
            if (image == null || (image.getWidth() != image.getHeight() && image.getWidth() != 2 * image.getHeight())) {
                throw new BedrockResourceException("resource_pack.bedrock.reason.head_texture", skin.toString());
            }
            data = TextureData.playerHead(image);
        } catch (IOException | RuntimeException e) {
            if (hash == null) {
                TranslationManager.warn("resource_pack.bedrock.texture.fallback", path, e.getLocalizedMessage());
                data = TextureData.MISSING;
            } else {
                TranslationManager.warn("resource_pack.bedrock.texture.skin_fallback", hash, e.getLocalizedMessage());
                data = this.readHeadSkin(PlayerHeadSkins.DEFAULT);
            }
        }
        this.headSkins.put(skin, data);
        return data;
    }

    @Nullable
    private TextureData readFromAtlas(Texture texture, Key atlasId) {
        Map<Texture, TextureData> atlasTextures = this.textures.computeIfAbsent(atlasId, ignored -> new HashMap<>());
        if (atlasTextures.containsKey(texture)) {
            return atlasTextures.get(texture);
        }
        TextureData data;
        try {
            Atlas atlas = this.atlas(atlasId);
            data = this.load(texture, atlasId, atlas);
            if (data != null) {
                // 在精灵拆分和调色后统一缩放，轮廓、几何和染色层共享同一份像素。
                TextureData scaled = this.rescale.resize(data);
                if (data != scaled && this.rescale.hasExclusions()) {
                    // 仅混合了排除层的图标才取回原图。各变体必须复用同一对象和轮廓缓存。
                    if (data.vanillaPath() != null) {
                        TextureData reference = data;
                        this.originals.put(scaled, () -> reference);
                    } else {
                        this.originals.put(scaled, () -> {
                            TextureData original = this.load(texture, atlasId, atlas);
                            this.originals.put(scaled, () -> original);
                            return original;
                        });
                    }
                }
                data = scaled;
            }
        } catch (IOException | RuntimeException e) {
            // 失败的 sprite 继续参与后续图集回退，所有候选失败时才汇总原因。
            String failure = atlasId + ": " + e.getLocalizedMessage();
            this.textureFailures.computeIfAbsent(atlasId, ignored -> new HashMap<>()).put(texture, failure);
            data = null;
        }
        atlasTextures.put(texture, data);
        return data;
    }

    @Nullable
    private TextureData load(Texture texture, Key atlasId, Atlas atlas) throws IOException {
        Key spriteId = texture.sprite();

        Atlas.TexturePalette palette = atlas.getTexturePalette(spriteId);
        if (palette != null) {
            try {
                return this.readPalette(palette);
            } catch (IOException | RuntimeException e) {
                throw new IOException("Failed to load palette texture " + ResourcePackUtils.texturePath(palette.resource()) + ": " + e.getMessage(), e);
            }
        }

        Atlas.TextureRegion region = atlas.getTextureRegion(spriteId);
        Key resourceId;
        if (region != null) {
            resourceId = region.resource();
        } else {
            resourceId = atlas.getSourceTexturePath(spriteId);
        }
        if (resourceId == null) {
            if (atlas.isDefined(spriteId)) {
                return null;
            }
            throw new IOException("Missing sprite " + spriteId + " in atlas " + atlasId);
        }

        try {
            TextureData data = this.loadResource(resourceId, region);
            return this.rescale.excludes(resourceId) ? data.excludeRescale() : data;
        } catch (IOException | RuntimeException e) {
            throw new IOException("Failed to load texture " + ResourcePackUtils.texturePath(resourceId) + ": " + e.getMessage(), e);
        }
    }

    private TextureData loadResource(Key resourceId, @Nullable Atlas.TextureRegion region) throws IOException {
        if (region != null) {
            BufferedImage sheet = this.spriteSheets.get(resourceId);
            if (sheet != null) {
                return unstitch(resourceId, region, sheet);
            }
        }
        String texturePath = ResourcePackUtils.texturePath(resourceId);
        JsonObject metadata;
        try {
            metadata = this.pack.readResourceMetadata(texturePath);
        } catch (IOException | RuntimeException e) {
            throw new IOException("Failed to read texture metadata " + texturePath + ".mcmeta: " + e.getMessage(), e);
        }
        BufferedImage image;
        try (InputStream input = this.pack.openResource(texturePath)) {
            if (input == null) {
                throw new IOException("Missing texture " + resourceId);
            }
            image = ClientPngReader.read(input);
            if (image == null) {
                throw new IOException("Invalid PNG texture " + resourceId);
            }
        }

        if (region == null) {
            TextureData data = JavaTextureAnimation.read(image, metadata, this.pack.version().isAtOrAbove(MinecraftVersion.V1_21_11));
            return this.withVanillaReference(resourceId, metadata, data);
        }
        this.spriteSheets.put(resourceId, image);
        return unstitch(resourceId, region, image);
    }

    private static TextureData unstitch(Key resourceId, Atlas.TextureRegion region, BufferedImage image) throws IOException {
        // 同一张原图的切片共用像素数据，切片不应用源图片的动画元数据
        UnstitchSource.Region rectangle = region.region();
        double scaleX = image.getWidth() / region.divisorX();
        double scaleY = image.getHeight() / region.divisorY();
        int x = (int) Math.floor(rectangle.x() * scaleX);
        int y = (int) Math.floor(rectangle.y() * scaleY);
        int width = (int) Math.floor(rectangle.width() * scaleX);
        int height = (int) Math.floor(rectangle.height() * scaleY);
        if (width <= 0 || height <= 0 || x < 0 || y < 0 || x > image.getWidth() - width || y > image.getHeight() - height) {
            throw new IOException("Invalid unstitch region for texture " + resourceId);
        }
        return new TextureData(image.getSubimage(x, y, width, height), null);
    }

    private Atlas atlas(Key id) throws IOException {
        Atlas atlas = this.atlases.get(id);
        if (atlas == null) {
            try {
                atlas = new Atlas(this.pack.readAtlas(id));
            } catch (IOException | RuntimeException e) {
                throw new IOException("Failed to load atlas assets/" + id.namespace() + "/atlases/" + id.value() + ".json: " + e.getMessage(), e);
            }
            this.atlases.put(id, atlas);
        }
        return atlas;
    }

    private TextureData readPalette(Atlas.TexturePalette palette) throws IOException {
        boolean modern = this.pack.version().packFormat().isAtOrAbove(PackVersion.PALETTE_TEXTURES_VERSION);
        Key keyTexture = modern ? Key.of(palette.key().namespace(), "palettes/" + palette.key().value()) : palette.key();
        Key valueTexture = modern ? Key.of(palette.palette().namespace(), "palettes/" + palette.palette().value()) : palette.palette();
        Map<Key, Int2IntMap> permutations = this.palettes.computeIfAbsent(palette.key(), key -> new HashMap<>());
        Int2IntMap colors = permutations.get(palette.palette());
        if (colors == null) {
            BufferedImage keys = this.paletteImage(keyTexture);
            BufferedImage values = this.paletteImage(valueTexture);
            int size = keys.getWidth() * keys.getHeight();
            if (size != values.getWidth() * values.getHeight()) {
                throw new IOException("Palette sizes differ: " + palette.key() + " and " + palette.palette());
            }
            colors = new Int2IntOpenHashMap(size);
            for (int i = 0; i < size; i++) {
                int key = keys.getRGB(i % keys.getWidth(), i / keys.getWidth());
                if ((key >>> 24) != 0) {
                    colors.put(key | 0xff000000, values.getRGB(i % values.getWidth(), i / values.getWidth()));
                }
            }
            permutations.put(palette.palette(), colors);
        }
        BufferedImage source = this.paletteImage(palette.resource());
        BufferedImage image = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
        // Java 调色忽略键的透明度，输出透明度相乘；生成的 sprite 不读取源动画元数据。
        for (int y = 0; y < source.getHeight(); y++) {
            for (int x = 0; x < source.getWidth(); x++) {
                int color = source.getRGB(x, y);
                int alpha = color >>> 24;
                if (alpha != 0) {
                    int opaque = color | 0xff000000;
                    int mapped = colors.getOrDefault(opaque, opaque);
                    color = ((alpha * (mapped >>> 24) / 255) << 24) | (mapped & 0xffffff);
                }
                image.setRGB(x, y, color);
            }
        }
        boolean excluded = this.rescale.excludes(palette.resource()) || this.rescale.excludes(keyTexture) || this.rescale.excludes(valueTexture);
        TextureData data = new TextureData(image, null);
        return excluded ? data.excludeRescale() : data;
    }

    private BufferedImage paletteImage(Key resource) throws IOException {
        BufferedImage image = this.paletteImages.get(resource);
        if (image == null) {
            try (InputStream input = this.pack.openResource(ResourcePackUtils.texturePath(resource))) {
                if (input == null || (image = ClientPngReader.read(input)) == null) {
                    throw new IOException("Missing or invalid palette texture " + resource);
                }
            } catch (IOException | RuntimeException e) {
                throw new IOException("Failed to load palette image " + ResourcePackUtils.texturePath(resource) + ": " + e.getMessage(), e);
            }
            this.paletteImages.put(resource, image);
        }
        return image;
    }
}
