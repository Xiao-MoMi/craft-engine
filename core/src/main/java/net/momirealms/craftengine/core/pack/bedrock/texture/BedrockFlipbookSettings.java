package net.momirealms.craftengine.core.pack.bedrock.texture;

import net.momirealms.craftengine.core.plugin.locale.TranslationManager;
import org.jetbrains.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.io.IOException;

public record BedrockFlipbookSettings(int maxSize, OnOversize onOversize) {
    public static final BedrockFlipbookSettings DEFAULT = new BedrockFlipbookSettings(BedrockTexture.MAX_FLIPBOOK_SIZE, OnOversize.RESIZE);

    public enum OnOversize {
        RESIZE, SKIP
    }

    public int frameSize(int originalSize, long count, String texture) {
        int size = originalSize;
        if (count > this.maxSize / size) {
            if (this.onOversize == OnOversize.SKIP || count > this.maxSize) {
                throw new Oversized(texture, originalSize, count, this.maxSize);
            }
            // Use whole mip steps so power-of-two source tiles stay power-of-two.
            do {
                size = Math.max(1, size / 2);
            } while (count > this.maxSize / size);
        }
        return size;
    }

    public void reportResize(String texture, int originalSize, int outputSize) {
        if (outputSize != originalSize) {
            TranslationManager.info("resource_pack.bedrock.flipbook.resized", texture, Integer.toString(originalSize), Integer.toString(outputSize), Integer.toString(this.maxSize));
        }
    }

    public Layout layout(TextureAnimation animation, String texture) {
        int size = Math.max(animation.width(), animation.height());
        if (animation.interpolate() && animation.duration() <= this.maxSize / size) {
            return new Layout(size, 1, null);
        }
        int interval = animation.interpolate() ? animation.uniformFrameTime() : animation.sampleInterval();
        if (interval != 0) {
            TextureAnimation.KeyFrames keys = animation.keyFrames();
            return new Layout(this.frameSize(size, keys.size(), texture), interval, keys);
        }
        // Unequal interpolated frame times need one baked sample per tick at any resolution.
        return new Layout(this.frameSize(size, animation.duration(), texture), 1, null);
    }

    public record Layout(int frameSize, int interval, @Nullable TextureAnimation.KeyFrames keys) {
        public BufferedImage render(TextureAnimation animation, int color) throws IOException {
            if (this.keys != null) {
                return this.keys.strip(color, this.frameSize);
            }
            BufferedImage strip = new BufferedImage(this.frameSize, Math.multiplyExact(this.frameSize, animation.duration()), BufferedImage.TYPE_INT_ARGB);
            animation.forEachFrame(color, (index, image) -> TextureAnimation.copyFrame(image, 0, 0, image.getWidth(), image.getHeight(), 0xffffff, strip, index));
            return strip;
        }
    }

    public static final class Oversized extends UnsupportedOperationException {
        public Oversized(String texture, int size, long count, int maxSize) {
            super("Flipbook " + texture + " needs " + count + " frames of " + size + " px within a " + maxSize + " px strip (bedrock.flipbook.max-size)");
        }
    }
}
