package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import kr.toxicity.hud.api.yaml.YamlObject;
import kr.toxicity.hud.equation.TEquation;
import kr.toxicity.hud.image.LoadedImage;
import kr.toxicity.hud.location.PixelLocation;
import kr.toxicity.hud.util.ImagesKt;
import net.momirealms.craftengine.bukkit.compatibility.betterhud.BetterHudCompassImages.Glyph;
import net.momirealms.craftengine.core.util.ImageUtils;
import org.jetbrains.annotations.Nullable;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;

final class BetterHudCompassImageCompiler {
    private final Path directory;
    private final BetterHudCompass.Assets output;
    private final PixelLocation pixel;
    private final double scaleX;
    private final double scaleY;
    private final double scale;
    private final boolean fade;
    private final Level[] levels;
    int maxWidth;

    BetterHudCompassImageCompiler(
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
        int[] colors = BetterHudCompassImages.colors(config, length);
        for (int t = 0; t < half; t++) {
            int level = half - t;
            double opacity = this.fade ? Math.sin((double) level / half * Math.PI / 2) : 1.0;
            int tint = colors.length == 0 ? 0xffffff : colors[t];
            this.levels[level] = new Level(size.evaluate(t), opacity, tint);
        }
    }

    @Nullable
    Glyph[] read(YamlObject files, String key) throws IOException {
        return files.get(key) instanceof YamlObject section ? this.read(section, key.equals("chain")) : null;
    }

    Glyph[] read(YamlObject section, boolean chain) throws IOException {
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
            int top = this.pixel.getY() + (int) Math.round((y + (fullHeight - height) / 2.0) * this.scaleY);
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

    private record Level(double scale, double opacity, int color) {
    }
}
