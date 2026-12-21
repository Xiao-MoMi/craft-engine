package net.momirealms.craftengine.core.pack.bedrock.font;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.momirealms.craftengine.core.font.BedrockImageRenderMode;
import net.momirealms.craftengine.core.font.BitmapImage;
import net.momirealms.craftengine.core.font.Image;
import net.momirealms.craftengine.core.font.ReferenceImage;
import net.momirealms.craftengine.core.plugin.locale.TranslationManager;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class GuiGlyphSelection {
    private final JavaFontResolver fonts;
    private final Map<Key, Int2ObjectMap<BedrockImageRenderMode>> byFont = new HashMap<>();

    GuiGlyphSelection(JavaFontResolver fonts) {
        this.fonts = fonts;
    }

    static GuiGlyphSelection resolve(JavaFontResolver fonts, Map<Key, List<GuiGlyphSelector>> configured, Map<Key, Image> images, Map<Key, BedrockImageRenderMode> modes) throws IOException {
        GuiGlyphSelection selection = new GuiGlyphSelection(fonts);
        for (Map.Entry<Key, List<GuiGlyphSelector>> entry : configured.entrySet()) {
            Key font = entry.getKey();
            if (!fonts.isManaged(font)) {
                GuiGlyphSelector.select(fonts, font, entry.getValue(), selection.codes(font));
            }
        }
        selection.includeImages(images, modes);
        for (Key font : selection.byFont.keySet()) {
            if (!fonts.fonts().contains(font)) {
                throw new IOException("Unknown GUI-only font " + font);
            }
        }
        return selection;
    }

    Int2ObjectMap<BedrockImageRenderMode> forFont(Key font) {
        return this.byFont.getOrDefault(font, Int2ObjectMaps.emptyMap());
    }

    private Int2ObjectMap<BedrockImageRenderMode> codes(Key font) {
        return this.byFont.computeIfAbsent(font, key -> new Int2ObjectOpenHashMap<>());
    }

    private void includeImages(Map<Key, Image> images, Map<Key, BedrockImageRenderMode> modes) throws IOException {
        boolean hasGlyphRequests = false;
        for (Map.Entry<Key, BedrockImageRenderMode> entry : modes.entrySet()) {
            BedrockImageRenderMode mode = entry.getValue();
            if (mode == BedrockImageRenderMode.GLYPH) {
                hasGlyphRequests = true;
            } else if (!this.includeImage(images.get(entry.getKey()), mode)) {
                TranslationManager.warn("resource_pack.bedrock.font.bitmap", entry.getKey().asString());
            }
        }
        // 先收齐独立图片，再用显式 glyph 补齐双用途码点，避免受原图和引用注册顺序影响。
        if (!hasGlyphRequests || this.byFont.isEmpty()) {
            return;
        }
        for (Map.Entry<Key, BedrockImageRenderMode> entry : modes.entrySet()) {
            if (entry.getValue() == BedrockImageRenderMode.GLYPH) {
                this.includeImage(images.get(entry.getKey()), BedrockImageRenderMode.GLYPH);
            }
        }
    }

    private boolean includeImage(Image image, BedrockImageRenderMode mode) throws IOException {
        ReferenceImage ref = image instanceof ReferenceImage reference ? reference : null;
        Image source = ref == null ? image : ref.image();
        if (!(source instanceof BitmapImage bitmap) || (ref != null && !bitmap.isValidCoordinate(ref.row(), ref.col()))) {
            return false;
        }
        Key font = bitmap.font();
        boolean glyphOnly = mode == BedrockImageRenderMode.GLYPH;
        if (this.fonts.isManaged(font) || (glyphOnly && this.forFont(font).isEmpty())) {
            return true;
        }
        Int2ObjectMap<Glyph> glyphs = this.fonts.resolve(font);
        if (glyphs.isEmpty()) {
            return false;
        }
        Int2ObjectMap<BedrockImageRenderMode> codes = this.codes(font);
        BufferedImage original = this.fonts.loadedBitmap(Key.of(bitmap.file()));
        int firstRow = ref == null ? 0 : ref.row();
        int firstColumn = ref == null ? 0 : ref.col();
        int endRow = ref == null ? bitmap.rows() : firstRow + 1;
        int endColumn = ref == null ? bitmap.columns() : firstColumn + 1;
        boolean complete = true;
        for (int row = firstRow; row < endRow; row++) {
            for (int column = firstColumn; column < endColumn; column++) {
                int code = bitmap.codepointAt(row, column);
                if (code == 0 || (glyphOnly && codes.get(code) != BedrockImageRenderMode.IMAGE)) {
                    continue;
                }
                Glyph glyph = glyphs.get(code);
                if (glyph == null || !matchesCell(glyph, bitmap, original, row, column)) {
                    complete = false;
                } else if (glyph.isGuiBitmap()) {
                    codes.merge(code, mode, BedrockImageRenderMode::merge);
                }
            }
        }
        return complete;
    }

    private static boolean matchesCell(Glyph glyph, BitmapImage bitmap, @Nullable BufferedImage original, int row, int column) {
        BufferedImage image = glyph.image();
        if (image == null) {
            return false;
        }
        // 混淆或覆盖包可能更换贴图路径。布局一致时，直接取 Java 字体最终选中的那一格。
        if (image != original && (glyph.height() != bitmap.height() || glyph.ascent() != bitmap.ascent())) {
            return false;
        }
        return glyph.width() == image.getWidth() / bitmap.columns()
                && glyph.sourceHeight() == image.getHeight() / bitmap.rows()
                && glyph.x() == column * glyph.width()
                && glyph.y() == row * glyph.sourceHeight();
    }
}
