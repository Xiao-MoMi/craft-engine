package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import kr.toxicity.hud.api.yaml.YamlElement;
import kr.toxicity.hud.api.yaml.YamlObject;
import kr.toxicity.hud.equation.TEquation;
import kr.toxicity.hud.image.LoadedImage;
import kr.toxicity.hud.location.PixelLocation;
import kr.toxicity.hud.util.ImagesKt;
import net.momirealms.craftengine.core.util.ImageUtils;
import org.jetbrains.annotations.Nullable;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

final class BetterHudCompassImages {
    private static final String[] DIRECTIONS = {"s", "sw", "w", "nw", "n", "ne", "e", "se"};
    private final Glyph[][] bearings;
    private final Glyph[] chain;
    private final Glyph[] point;
    private final Map<String, Glyph[]> custom = new HashMap<>();
    private final int maxWidth;
    private final int directions;

    BetterHudCompassImages(
            YamlObject config,
            File directory,
            BetterHudCompass.Assets output,
            int length,
            PixelLocation pixel,
            double scaleX,
            double scaleY
    ) throws IOException {
        YamlObject files = config.get("file").asObject();
        Compiler compiler = new Compiler(
                config,
                directory.toPath().toRealPath(),
                output,
                length,
                pixel,
                scaleX,
                scaleY
        );
        this.chain = compiler.read(files, "chain");
        this.point = compiler.read(files, "point");
        this.bearings = new Glyph[4 * length + 1][];
        Arrays.fill(this.bearings, this.chain);
        int count = 0;
        for (int i = 0; i < DIRECTIONS.length; i++) {
            Glyph[] glyphs = compiler.read(files, DIRECTIONS[i]);
            this.bearings[(i * length + 1) / 2] = glyphs;
            if (glyphs != null) {
                count++;
            }
        }
        this.bearings[4 * length] = this.bearings[0];
        this.directions = Math.min(2, count);
        if (files.get("custom-icon") instanceof YamlObject icons) {
            for (Map.Entry<String, YamlElement> entry : icons) {
                this.custom.put(entry.getKey(), compiler.read(entry.getValue().asObject(), false));
            }
        }
        this.maxWidth = compiler.maxWidth;
    }

    @Nullable
    Glyph bearing(int index, int level) {
        Glyph[] glyphs = index < 0 || index >= this.bearings.length ? this.chain : this.bearings[index];
        return glyphs != null ? glyphs[level] : null;
    }

    @Nullable
    Glyph[] pointer(@Nullable String icon) {
        return icon == null ? this.point : this.custom.getOrDefault(icon, this.point);
    }

    boolean hasPointers() {
        return this.point != null || !this.custom.isEmpty();
    }

    int maxWidth() {
        return this.maxWidth;
    }

    int directions() {
        return this.directions;
    }

    int slots(int length) {
        return this.chain == null ? this.directions : length - 1;
    }

    record Glyph(
            int texture,
            int x,
            int y,
            int width,
            int drawWidth,
            int drawHeight,
            boolean chain
    ) {
    }

    private record Level(double scale, double opacity, int color) {
    }

    static int[] colors(YamlObject config, int length) {
        if (!(config.get("color-equation") instanceof YamlObject color)) {
            return new int[0];
        }
        TEquation red = new TEquation(color.get("r").asString());
        TEquation green = new TEquation(color.get("g").asString());
        TEquation blue = new TEquation(color.get("b").asString());
        int[] colors = new int[(length + 1) / 2];
        for (int t = 0; t < colors.length; t++) {
            colors[t] = channel(red, t) << 16 | channel(green, t) << 8 | channel(blue, t);
        }
        return colors;
    }

    private static int channel(TEquation equation, int t) {
        double value = equation.evaluate(t);
        if (value < 0 || value > 255) {
            throw new IllegalArgumentException("Invalid compass color at t=" + t);
        }
        return (int) value;
    }

    private static final class Compiler {
        private final Path directory;
        private final BetterHudCompass.Assets output;
        private final PixelLocation pixel;
        private final double scaleX;
        private final double scaleY;
        private final double scale;
        private final boolean fade;
        private final Level[] levels;
        private int maxWidth;

        private Compiler(
                YamlObject config,
                Path directory,
                BetterHudCompass.Assets output,
                int length,
                PixelLocation pixel,
                double scaleX,
                double scaleY
        ) {
            this.directory = directory;
            this.output = output;
            this.pixel = pixel;
            this.scaleX = scaleX;
            this.scaleY = scaleY;
            this.scale = config.getAsDouble("scale", 1.0);
            this.fade = config.getAsBoolean("apply-opacity", false);
            int half = (length + 1) / 2;
            this.levels = new Level[half + 1];
            TEquation size = new TEquation(config.getAsString("scale-equation", "1"));
            int[] colors = colors(config, length);
            for (int t = 0; t < half; t++) {
                int level = half - t;
                double opacity = this.fade ? Math.sin((double) level / half * Math.PI / 2) : 1.0;
                int tint = colors.length == 0 ? 0xffffff : colors[t];
                this.levels[level] = new Level(size.evaluate(t), opacity, tint);
            }
        }

        @Nullable
        private Glyph[] read(YamlObject files, String key) throws IOException {
            return files.get(key) instanceof YamlObject section ? this.read(section, key.equals("chain")) : null;
        }

        private Glyph[] read(YamlObject section, boolean chain) throws IOException {
            Path path = this.directory.resolve(section.get("name").asString()).toRealPath();
            if (!path.startsWith(this.directory)) {
                throw new IOException("Compass image outside assets directory " + path);
            }
            BufferedImage source = ImageIO.read(path.toFile());
            LoadedImage loaded = source == null ? null : ImagesKt.removeEmptySide(source);
            if (loaded == null) {
                throw new IOException("Invalid compass image " + path);
            }
            BufferedImage image = loaded.getImage();
            int x = section.getAsInt("x", 0);
            int y = section.getAsInt("y", 0);
            double opacity = section.getAsDouble("opacity", 1.0);
            // 上游渐隐分支只使用全局缩放与方程值，不再乘图标自身的 scale。
            double localScale = this.fade ? 1.0 : section.getAsDouble("scale", 1.0);
            int fullHeight = (int) Math.round(image.getHeight() * this.scale);
            Glyph[] result = new Glyph[this.levels.length];
            for (int i = 1; i < result.length; i++) {
                Level level = this.levels[i];
                int height = (int) Math.round(image.getHeight() * this.scale * (level.scale * localScale));
                double bitmapWidth = image.getWidth() * ((double) height / image.getHeight());
                int width = (int) Math.round(bitmapWidth);
                this.maxWidth = Math.max(this.maxWidth, width);
                int top = this.pixel.getY() + (int) Math.round((y + (fullHeight - height) / 2) * this.scaleY);
                double alpha = level.opacity * opacity;
                BufferedImage texture = alpha == 1 ? image : ImagesKt.withOpacity(image, alpha);
                if (this.pixel.getOpacity() < 1.0) {
                    texture = ImagesKt.withOpacity(texture, this.pixel.getOpacity());
                }
                if (level.color != 0xffffff) {
                    texture = ImageUtils.multiplyColor(texture, level.color);
                }
                int id = this.output.texture(texture);
                result[i] = new Glyph(
                        id,
                        x,
                        top,
                        width,
                        (int) Math.round(bitmapWidth * this.scaleX),
                        (int) Math.round(height * this.scaleY),
                        chain
                );
            }
            return result;
        }
    }
}
