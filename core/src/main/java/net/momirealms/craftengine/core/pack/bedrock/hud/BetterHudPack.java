package net.momirealms.craftengine.core.pack.bedrock.hud;

import net.momirealms.craftengine.bedrock.BedrockPackFiles;
import net.momirealms.craftengine.bedrock.text.BetterHudFrame;
import net.momirealms.craftengine.bedrock.text.BetterHudMapping;
import net.momirealms.craftengine.core.util.ImageUtils;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

public final class BetterHudPack {
    private final String namespace;
    private final Fonts fonts;
    private final List<Slot> slots;
    private final List<BufferedImage> textures;
    private final String prefix;
    private final BetterHudMapping mapping;

    public BetterHudPack(String namespace, Fonts fonts, List<Slot> slots, List<BufferedImage> textures) {
        this(namespace, fonts, slots, textures, null);
    }

    public BetterHudPack(String namespace, List<BufferedImage> textures, BetterHudMapping mapping) {
        this(namespace, new Fonts(mapping.defaultFont(), mapping.spaceFont()), List.of(), textures, mapping);
    }

    private BetterHudPack(String namespace, Fonts fonts, List<Slot> slots, List<BufferedImage> textures, @Nullable BetterHudMapping mapping) {
        if (namespace.isBlank() || slots.size() > BetterHudFrame.MAX_SLOTS || textures.size() > BetterHudTextures.MAX_TEXTURES) {
            throw new IllegalArgumentException("Invalid BetterHud namespace or layout size");
        }
        this.namespace = namespace;
        this.fonts = fonts;
        this.slots = List.copyOf(slots);
        this.textures = List.copyOf(textures);
        this.mapping = mapping;
        this.prefix = BetterHudFrame.PREFIX + this.fingerprint();
    }

    @Nullable
    public BetterHudMapping mapping() {
        return this.mapping;
    }

    public String namespace() {
        return this.namespace;
    }

    public Fonts fonts() {
        return this.fonts;
    }

    public List<Slot> slots() {
        return this.slots;
    }

    public List<BufferedImage> textures() {
        return this.textures;
    }

    public String prefix() {
        return this.prefix;
    }

    private String fingerprint() {
        // 代理和后端必须共用同一套槽位、纹理编号，不能在玩家每次刷新时比较布局。
        MessageDigest digest = BedrockPackFiles.sha256();
        digest.update(this.namespace.getBytes(StandardCharsets.UTF_8));
        ByteBuffer metadata = ByteBuffer.allocate(49);
        digest.update(metadata.putInt(this.slots.size()).flip());
        if (this.mapping != null) {
            digest.update(this.mapping.encode());
        } else {
            if (!this.fonts.defaultFont.equals(this.namespace + ":default")) {
                digest.update(this.fonts.defaultFont.getBytes(StandardCharsets.UTF_8));
            }
            if (!this.fonts.spaceFont.equals(this.namespace + ":space")) {
                digest.update((byte) 0);
                digest.update(this.fonts.spaceFont.getBytes(StandardCharsets.UTF_8));
            }
        }
        for (Slot slot : this.slots) {
            metadata.clear().putDouble(slot.guiX).putDouble(slot.guiY).putInt(slot.layer);
            // 用类型的最高位标记固定属性。纯动态布局继续使用原指纹，帧内仍保留全部字段。
            int kind = slot.kind.id();
            metadata.put((byte) (slot.image == null ? kind : kind | 0x80)).putDouble(slot.scale).putDouble(slot.opacity);
            if (slot.image != null) {
                metadata.putInt(slot.image.width).putInt(slot.image.height).putInt(slot.image.texture);
            }
            digest.update(metadata.flip());
        }
        ImageUtils.PixelDigest pixels = new ImageUtils.PixelDigest();
        for (BufferedImage texture : this.textures) {
            pixels.update(digest, texture);
        }
        return HexFormat.of().formatHex(digest.digest(), 0, 8);
    }

    public record Fonts(String defaultFont, String spaceFont) {
    }

    public record Assets(@Nullable BetterHudPack pack, Set<Key> fonts) {
        public static final Assets EMPTY = new Assets(null, Set.of());
    }

    public record ImageProperties(int width, int height, int texture) {
        // 只固定所有可见帧共有的属性。尺寸 0 和纹理 -1 表示仍从帧读取，纹理 0 是有效编号。
        @Nullable
        public static ImageProperties include(@Nullable ImageProperties previous, int width, int height, int texture) {
            if (!BetterHudFrame.validImageSize(width, height)) {
                return previous;
            }
            if (previous == null) {
                return new ImageProperties(width, height, texture);
            }
            int w = previous.width == width ? width : 0;
            int h = previous.height == height ? height : 0;
            int id = previous.texture == texture ? texture : -1;
            if (w == previous.width && h == previous.height && id == previous.texture) {
                return previous;
            }
            return new ImageProperties(w, h, id);
        }
    }

    public record Slot(
            double guiX,
            double guiY,
            int layer,
            BetterHudMapping.Kind kind,
            double scale,
            double opacity,
            @Nullable ImageProperties image
    ) {
        public Slot(double guiX, double guiY, int layer, BetterHudMapping.Kind kind, double scale) {
            this(
                    guiX,
                    guiY,
                    layer,
                    kind,
                    scale,
                    1
            );
        }

        public Slot(
                double guiX,
                double guiY,
                int layer,
                BetterHudMapping.Kind kind,
                double scale,
                double opacity
        ) {
            this(
                    guiX,
                    guiY,
                    layer,
                    kind,
                    scale,
                    opacity,
                    null
            );
        }

        public Slot {
            if (!Double.isFinite(guiX) || !Double.isFinite(guiY) || !Double.isFinite(scale) || scale <= 0
                    || !Double.isFinite(opacity) || opacity < 0 || opacity > 1) {
                throw new IllegalArgumentException("Invalid BetterHud position or scale");
            }
        }
    }
}
