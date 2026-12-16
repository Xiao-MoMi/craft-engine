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
    private final String defaultFont;
    private final List<Slot> slots;
    private final List<BufferedImage> textures;
    private final String prefix;
    private final BetterHudMapping mapping;

    public BetterHudPack(String namespace, String defaultFont, List<Slot> slots, List<BufferedImage> textures) {
        this(namespace, defaultFont, slots, textures, null);
    }

    public BetterHudPack(String namespace, List<BufferedImage> textures, BetterHudMapping mapping) {
        this(namespace, mapping.defaultFont(), List.of(), textures, mapping);
    }

    private BetterHudPack(String namespace, String defaultFont, List<Slot> slots, List<BufferedImage> textures, @Nullable BetterHudMapping mapping) {
        if (namespace.isBlank() || slots.size() > BetterHudFrame.MAX_SLOTS || textures.size() > BetterHudTextures.MAX_TEXTURES) {
            throw new IllegalArgumentException("Invalid BetterHud namespace or layout size");
        }
        this.namespace = namespace;
        this.defaultFont = defaultFont;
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

    public String defaultFont() {
        return this.defaultFont;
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
        ByteBuffer metadata = ByteBuffer.allocate(40);
        digest.update(metadata.putInt(this.slots.size()).flip());
        if (this.mapping != null) {
            digest.update(this.mapping.encode());
        } else if (!this.defaultFont.equals(this.namespace + ":default")) {
            digest.update(this.defaultFont.getBytes(StandardCharsets.UTF_8));
        }
        for (Slot slot : this.slots) {
            metadata.clear().putDouble(slot.guiX).putDouble(slot.guiY).putInt(slot.layer);
            digest.update(metadata.put((byte) (slot.image ? 1 : 0)).putDouble(slot.scale).putDouble(slot.opacity).flip());
        }
        ImageUtils.PixelDigest pixels = new ImageUtils.PixelDigest();
        for (BufferedImage texture : this.textures) {
            pixels.update(digest, texture);
        }
        return HexFormat.of().formatHex(digest.digest(), 0, 8);
    }

    public record Assets(@Nullable BetterHudPack pack, Set<Key> fonts) {
        public static final Assets EMPTY = new Assets(null, Set.of());
    }

    public record Slot(
            double guiX,
            double guiY,
            int layer,
            boolean image,
            double scale,
            double opacity
    ) {
        public Slot(double guiX, double guiY, int layer, boolean image, double scale) {
            this(
                    guiX,
                    guiY,
                    layer,
                    image,
                    scale,
                    1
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
