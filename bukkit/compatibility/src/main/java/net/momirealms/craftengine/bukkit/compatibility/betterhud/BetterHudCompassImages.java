package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import kr.toxicity.hud.api.yaml.YamlElement;
import kr.toxicity.hud.api.yaml.YamlObject;
import kr.toxicity.hud.equation.TEquation;
import kr.toxicity.hud.location.PixelLocation;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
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
        BetterHudCompassImageCompiler compiler = new BetterHudCompassImageCompiler(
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
}
