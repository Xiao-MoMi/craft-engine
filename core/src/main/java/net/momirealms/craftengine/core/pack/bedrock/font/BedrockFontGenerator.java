package net.momirealms.craftengine.core.pack.bedrock.font;

import com.google.gson.stream.JsonWriter;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.momirealms.craftengine.bedrock.BedrockPackLayout;
import net.momirealms.craftengine.bedrock.text.ContainerTitleLayout;
import net.momirealms.craftengine.bedrock.text.FontData;
import net.momirealms.craftengine.core.font.BedrockImageRenderMode;
import net.momirealms.craftengine.core.font.FontManager;
import net.momirealms.craftengine.core.pack.bedrock.JavaResourcePack;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.util.Key;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class BedrockFontGenerator {
    private static final int SPACER_PAGE = ContainerTitleLayout.SPACER_FIRST >>> 8;

    private BedrockFontGenerator() {
    }

    public static void write(JavaResourcePack resources, Path root) throws IOException {
        write(resources, root, root.resolve(BedrockPackLayout.FONTS));
    }

    public static void write(JavaResourcePack resources, Path root, Path fontFile) throws IOException {
        write(resources, root, fontFile, Set.of());
    }

    public static FontData write(JavaResourcePack resources, Path root, Path fontFile, Set<Key> managedFonts) throws IOException {
        JavaFontResolver fonts = new JavaFontResolver(resources, JavaFontResolver.FontOptions.DEFAULT, Config.createBedrockFontExclusionFilter(), managedFonts);
        FontManager manager = CraftEngine.instance().fontManager();
        GuiGlyphSelection selected = GuiGlyphSelection.resolve(fonts, Config.bedrockGuiOnlyGlyphs(), manager.loadedImages(), manager.bedrockImageModes());
        return write(fonts, Config.bedrockFontVerticalOffsets().keySet(), selected, root, fontFile);
    }

    static void write(JavaFontResolver fonts, Set<Key> nativeFonts, Path root, Path fontFile) throws IOException {
        write(fonts, nativeFonts, new GuiGlyphSelection(fonts), root, fontFile);
    }

    static FontData write(JavaFontResolver fonts, Set<Key> nativeFonts, GuiGlyphSelection selection, Path root, Path fontFile) throws IOException {
        // 所有字体共用的位图页和码位
        GlyphAtlas atlas = new GlyphAtlas();
        GuiGlyphAssets images = new GuiGlyphAssets(root);

        Map<String, FontData.Font> entries = new LinkedHashMap<>();
        for (Key font : fonts.fonts()) {
            Int2ObjectMap<Glyph> glyphs = fonts.resolve(font);
            boolean excluded = fonts.isExcluded(font);
            Int2ObjectMap<BedrockImageRenderMode> selected = selection.forFont(font);
            images.write(font, selected.keySet(), glyphs);
            if (glyphs.isEmpty() && !excluded) {
                continue;
            }
            entries.put(font.asString(), atlas.allocateFont(font, glyphs, selected, nativeFonts.contains(font), excluded));
        }
        Path directory = Files.createDirectories(root.resolve("font"));
        atlas.writePages(directory);
        copySpacerPage(directory);
        Files.createDirectories(fontFile.getParent());
        FontData data = new FontData(entries, images.fonts());
        try (JsonWriter writer = new JsonWriter(Files.newBufferedWriter(fontFile))) {
            data.write(writer);
        }
        return data;
    }

    private static void copySpacerPage(Path directory) throws IOException {
        // 容器标题的正间距字形固定为 2–33 像素，所有资源包共用同一张 E2 页。
        String resource = "/bedrock/font/glyph_E2.png";
        try (InputStream input = BedrockFontGenerator.class.getResourceAsStream(resource)) {
            if (input == null) {
                throw new IOException("Missing bundled spacer page " + resource);
            }
            Files.copy(input, GlyphPage.file(directory, SPACER_PAGE), StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
