package net.momirealms.craftengine.core.pack.bedrock.texture;

import net.momirealms.craftengine.core.util.ImageUtils;

import java.awt.image.BufferedImage;
import java.util.Map;
import java.util.TreeMap;

public final class BedrockTextureRescaleSettings {
    public static final BedrockTextureRescaleSettings DEFAULT = new BedrockTextureRescaleSettings(Map.of(
            8192,
            4096,
            4096,
            2048,
            2048,
            1024
    ));
    public static final BedrockTextureRescaleSettings DISABLED = new BedrockTextureRescaleSettings(Map.of());
    private final int[] thresholds;
    private final int[] targets;
    private final int maxSize;

    public BedrockTextureRescaleSettings(Map<Integer, Integer> rules) {
        this.thresholds = new int[rules.size()];
        this.targets = new int[rules.size()];
        int index = 0;
        int largest = 0;
        int upperBound = Integer.MAX_VALUE;
        for (Map.Entry<Integer, Integer> rule : new TreeMap<>(rules).descendingMap().entrySet()) {
            int threshold = rule.getKey();
            int target = rule.getValue();
            if (threshold < 1 || target < 1) {
                throw new IllegalArgumentException("Texture dimensions must be positive");
            }
            this.thresholds[index] = threshold;
            this.targets[index++] = target;
            largest = Math.max(largest, Math.min(target, upperBound));
            upperBound = threshold - 1;
        }
        // 每档最大输出受原图所在区间限制，未命中的原图也要计入合图上限。
        this.maxSize = Math.max(largest, upperBound);
    }

    public int maxSize() {
        return this.maxSize;
    }

    public int targetSize(int longestSide) {
        for (int i = 0; i < this.thresholds.length; i++) {
            if (longestSide >= this.thresholds[i]) {
                return Math.min(longestSide, this.targets[i]);
            }
        }
        return longestSide;
    }

    public BufferedImage resize(BufferedImage image) {
        return this.resizeFrames(image, image.getWidth(), image.getHeight());
    }

    public TextureData resize(TextureData data) {
        if (data.isMissing() || data.packedHead() || data.vanillaPath() != null) {
            return data;
        }
        TextureAnimation animation = data.animation();
        if (animation == null) {
            BufferedImage image = this.resize(data.image());
            return image == data.image() ? data : new TextureData(image, null);
        }
        BufferedImage sheet = this.resizeFrames(animation.sheet(), animation.width(), animation.height());
        if (sheet == animation.sheet()) {
            return data;
        }
        int columns = animation.sheet().getWidth() / animation.width();
        int rows = animation.sheet().getHeight() / animation.height();
        TextureAnimation scaled = new TextureAnimation(
                sheet,
                sheet.getWidth() / columns,
                sheet.getHeight() / rows,
                animation.frames(),
                animation.interpolate(),
                animation.gpuInterpolation(),
                animation.duration()
        );
        return new TextureData(scaled.firstFrame(), scaled);
    }

    private BufferedImage resizeFrames(BufferedImage sheet, int width, int height) {
        int side = Math.max(width, height);
        int target = this.targetSize(side);
        if (target == side) {
            return sheet;
        }
        int scaledWidth = ImageUtils.scaledDimension(width, side, target);
        int scaledHeight = ImageUtils.scaledDimension(height, side, target);
        return ImageUtils.resizeNearest(sheet, width, height, scaledWidth, scaledHeight);
    }
}
