package net.momirealms.craftengine.core.pack.bedrock.texture;

import net.momirealms.craftengine.bedrock.PlayerHeadTexture;
import net.momirealms.craftengine.core.util.ImageUtils;
import org.jetbrains.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.io.IOException;

public record TextureData(
        BufferedImage image,
        @Nullable TextureAnimation animation,
        @Nullable String vanillaPath,
        boolean packedHead,
        boolean rescaleExcluded,
        @Nullable TextureData scaledVanilla
) {

    static final TextureData MISSING = missingTexture();

    public TextureData(BufferedImage image, @Nullable TextureAnimation animation) {
        this(image, animation, null);
    }

    public TextureData(BufferedImage image, @Nullable TextureAnimation animation, @Nullable String vanillaPath) {
        this(image, animation, vanillaPath, false);
    }

    public TextureData(BufferedImage image, @Nullable TextureAnimation animation, @Nullable String vanillaPath, boolean packedHead) {
        this(
                image,
                animation,
                vanillaPath,
                packedHead,
                false,
                null
        );
    }

    TextureData excludeRescale() {
        return new TextureData(
                this.image,
                this.animation,
                this.vanillaPath,
                this.packedHead,
                true,
                null
        );
    }

    public TextureData forDerivedImage() {
        return this.scaledVanilla == null ? this : this.scaledVanilla;
    }

    static TextureData playerHead(BufferedImage skin) {
        return new TextureData(PlayerHeadTexture.crop(skin), null, null, true);
    }

    public int terrainWidth() {
        return this.packedHead ? this.image.getWidth() : Math.max(this.image.getWidth(), this.image.getHeight());
    }

    public int terrainHeight() {
        return this.packedHead ? this.image.getHeight() : Math.max(this.image.getWidth(), this.image.getHeight());
    }

    private static TextureData missingTexture() {
        BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                image.setRGB(x, y, ((x < 8) == (y < 8)) ? 0xfff800f8 : 0xff000000);
            }
        }
        return new TextureData(image, null);
    }

    public boolean isMissing() {
        return this == MISSING;
    }

    public void forEachFrame(int color, TextureAnimation.FrameConsumer consumer) throws IOException {
        if (this.animation == null) {
            consumer.accept(0, this.coloredImage(color));
        } else {
            this.animation.forEachFrame(color, consumer);
        }
    }

    private BufferedImage coloredImage(int color) {
        return color == 0xffffff || this.isMissing() ? this.image : ImageUtils.multiplyColor(this.forDerivedImage().image, color);
    }

    @Nullable
    public BedrockTexture staticTexture(int color) {
        if (this.animation != null) {
            return null;
        }
        return new BedrockTexture(this.coloredImage(color), color == 0xffffff ? this.vanillaPath : null);
    }
}
