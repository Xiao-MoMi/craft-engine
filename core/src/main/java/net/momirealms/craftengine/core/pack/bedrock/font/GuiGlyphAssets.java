package net.momirealms.craftengine.core.pack.bedrock.font;

import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.IntArrays;
import it.unimi.dsi.fastutil.ints.IntSet;
import net.momirealms.craftengine.bedrock.text.GuiGlyphImage;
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

    void write(Key font, IntSet selected, Int2ObjectMap<Glyph> glyphs) throws IOException {
        if (selected.isEmpty()) {
            return;
        }
        if (this.textures.isEmpty()) {
            Files.createDirectories(this.directory);
        }
        Int2ObjectMap<String> images = new Int2ObjectLinkedOpenHashMap<>(selected.size());
        int[] codes = selected.toIntArray();
        IntArrays.quickSort(codes);
        for (int code : codes) {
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
        int width = (int) glyph.advance() - 1;
        String name = Integer.toString(this.textures.size(), 36);
        String token = GuiGlyphImage.encode(width, glyph.height(), glyph.ascent(), name);
        int[] pixels = new int[Math.multiplyExact(width, glyph.height())];
        GlyphPage.drawGlyph(glyph, pixels, width, width, 0);
        try (OutputStream output = Files.newOutputStream(this.directory.resolve(name + ".png"))) {
            PngOptimizer.writeArgb(output, width, glyph.height(), pixels);
        }
        this.textures.put(glyph, token);
        return token;
    }

    Map<String, Int2ObjectMap<String>> fonts() {
        return this.fonts;
    }
}
