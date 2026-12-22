package net.momirealms.craftengine.core.pack.bedrock.texture;

import net.momirealms.craftengine.core.util.ImageUtils;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.ResourcePackUtils;

import java.awt.image.BufferedImage;
import java.util.*;
import java.util.regex.Pattern;

public final class BedrockTextureRescaleSettings {
    public static final Map<Integer, Integer> DEFAULT_RULES = Map.of(
            8192,
            4096,
            4096,
            2048,
            2048,
            1024
    );
    public static final BedrockTextureRescaleSettings DEFAULT = new BedrockTextureRescaleSettings(DEFAULT_RULES);
    public static final BedrockTextureRescaleSettings DISABLED = new BedrockTextureRescaleSettings(Map.of());
    private final int[] thresholds;
    private final int[] targets;
    private final int maxSize;
    private final Set<String> excludedPaths;
    private final List<Pattern> excludedPatterns;

    public BedrockTextureRescaleSettings(Map<Integer, Integer> rules) {
        this(rules, List.of());
    }

    public BedrockTextureRescaleSettings(Map<Integer, Integer> rules, List<String> exclusions) {
        Set<String> paths = new HashSet<>();
        List<Pattern> patterns = new ArrayList<>();
        for (String exclusion : exclusions) {
            if (exclusion.indexOf('*') < 0) {
                paths.add(exclusion);
            } else {
                patterns.add(compilePattern(exclusion));
            }
        }
        this.excludedPaths = Set.copyOf(paths);
        this.excludedPatterns = List.copyOf(patterns);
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

    private static Pattern compilePattern(String glob) {
        StringBuilder pattern = new StringBuilder();
        int start = 0;
        for (int i = glob.indexOf('*'); i >= 0; i = glob.indexOf('*', start)) {
            pattern.append(Pattern.quote(glob.substring(start, i)));
            if (glob.startsWith("**/", i) && (i == 0 || glob.charAt(i - 1) == '/')) {
                pattern.append("(?:.*/)?");
                start = i + 3;
            } else if (glob.startsWith("**", i)) {
                pattern.append(".*");
                start = i + 2;
            } else {
                pattern.append("[^/]*");
                start = i + 1;
            }
        }
        return Pattern.compile(pattern.append(Pattern.quote(glob.substring(start))).toString());
    }

    public boolean hasExclusions() {
        return !this.excludedPaths.isEmpty() || !this.excludedPatterns.isEmpty();
    }

    public boolean excludes(Key texture) {
        return this.hasExclusions() && this.excludes(ResourcePackUtils.texturePath(texture));
    }

    public boolean excludes(String path) {
        if (this.excludedPaths.contains(path)) {
            return true;
        }
        for (Pattern pattern : this.excludedPatterns) {
            if (pattern.matcher(path).matches()) {
                return true;
            }
        }
        return false;
    }

    public BedrockTextureRescaleSettings forSource(String path) {
        return this.excludes(path) ? DISABLED : this;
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
        if (data.isMissing() || data.packedHead() || data.rescaleExcluded()) {
            return data;
        }
        TextureAnimation animation = data.animation();
        if (animation == null) {
            BufferedImage image = this.resize(data.image());
            if (image == data.image()) {
                return data;
            }
            TextureData scaled = new TextureData(image, null);
            // 原版直引仍用原始像素生成轮廓，只有实际写出的派生纹理使用缩图。
            return data.vanillaPath() == null ? scaled : new TextureData(
                    data.image(),
                    null,
                    data.vanillaPath(),
                    false,
                    false,
                    scaled
            );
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
