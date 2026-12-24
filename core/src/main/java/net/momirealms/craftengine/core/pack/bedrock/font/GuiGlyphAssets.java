package net.momirealms.craftengine.core.pack.bedrock.font;

import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.momirealms.craftengine.bedrock.text.GuiGlyphImage;
import net.momirealms.craftengine.core.font.BedrockImageRenderMode;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.PngOptimizer;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

final class GuiGlyphAssets {
    private final Path directory;
    private final Map<Glyph, String> textures = new HashMap<>();
    private final Map<String, Int2ObjectMap<String>> fonts = new LinkedHashMap<>();

    GuiGlyphAssets(Path root) {
        this.directory = root.resolve(GuiGlyphImage.DIRECTORY);
    }

    void write(Key font, Int2ObjectMap<BedrockImageRenderMode> selected, Int2ObjectMap<Glyph> glyphs) throws IOException {
        if (selected.isEmpty()) {
            return;
        }
        IntArrayList codes = new IntArrayList();
        for (Int2ObjectMap.Entry<BedrockImageRenderMode> entry : Int2ObjectMaps.fastIterable(selected)) {
            if (entry.getValue() != BedrockImageRenderMode.GLYPH) {
                codes.add(entry.getIntKey());
            }
        }
        if (codes.isEmpty()) {
            return;
        }
        if (this.textures.isEmpty()) {
            Files.createDirectories(this.directory);
        }
        Int2ObjectMap<String> images = new Int2ObjectLinkedOpenHashMap<>(codes.size());
        codes.unstableSort(null);
        for (int i = 0; i < codes.size(); i++) {
            int code = codes.getInt(i);
            Glyph glyph = glyphs.get(code);
            if (glyph == null || !glyph.isGuiBitmap()) {
                throw new IOException("GUI-only glyph " + font + "/U+" + Integer.toHexString(code) + " needs a visible bitmap");
            }
            images.put(code, this.texture(glyph));
        }
        this.fonts.put(font.asString(), images);
    }

    private String texture(Glyph glyph) throws IOException {
        String existing = this.textures.get(glyph);
        if (existing != null) {
            return existing;
        }
        int displayWidth = (int) glyph.advance() - 1;
        String name = Integer.toString(this.textures.size(), 36);
        String token = GuiGlyphImage.encode(displayWidth, glyph.height(), glyph.ascent(), name);
        // 布局沿用 Java 字形度量，独立贴图按源像素裁切，缩放交给客户端。
        int sourceWidth = glyph.actualWidth();
        int sourceHeight = glyph.sourceHeight();
        int[] pixels = glyph.image().getRGB(
                glyph.x(),
                glyph.y(),
                sourceWidth,
                sourceHeight,
                null,
                0,
                sourceWidth
        );
        try (OutputStream output = Files.newOutputStream(this.directory.resolve(name + ".png"))) {
            PngOptimizer.writeArgb(output, sourceWidth, sourceHeight, pixels);
        }
        this.textures.put(glyph, token);
        return token;
    }

    Map<String, Int2ObjectMap<String>> fonts() {
        return this.fonts;
    }
}
