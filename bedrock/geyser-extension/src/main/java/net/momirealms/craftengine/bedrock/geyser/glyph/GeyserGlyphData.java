package net.momirealms.craftengine.bedrock.geyser.glyph;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import net.momirealms.craftengine.bedrock.text.ContainerTitleLayout;
import net.momirealms.craftengine.bedrock.text.FontData;
import net.momirealms.craftengine.bedrock.text.FontGlyph;
import org.jetbrains.annotations.Nullable;

import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;

public final class GeyserGlyphData {
    public static final GeyserGlyphData EMPTY = new GeyserGlyphData();
    private final FontData data;
    private final Map<String, Integer> verticalOffsets;
    private final Map<String, Int2IntMap> replacements = new HashMap<>();
    private final BitSet imageCharacters = new BitSet();
    @Nullable
    private final ContainerTitleLayout layout;

    private GeyserGlyphData() {
        this.data = FontData.EMPTY;
        this.verticalOffsets = Map.of();
        this.layout = null;
    }

    public GeyserGlyphData(FontData data, Map<String, Integer> verticalOffsets) {
        this.data = data;
        this.verticalOffsets = verticalOffsets;
        this.layout = new ContainerTitleLayout(data);
        for (Map.Entry<String, FontData.Font> font : data.fonts().entrySet()) {
            Int2ObjectMap<FontGlyph> glyphs = font.getValue().mappedGlyphs();
            for (Int2ObjectMap.Entry<FontGlyph> entry : Int2ObjectMaps.fastIterable(glyphs)) {
                int code = entry.getIntKey();
                FontGlyph glyph = entry.getValue();
                if (glyph.character() != code && (glyph.visible() || font.getValue().advance(code, false) < 0)) {
                    this.replacements.computeIfAbsent(font.getKey(), key -> new Int2IntOpenHashMap()).put(code, glyph.character());
                }
            }
        }
        data.guiImages().forEach((font, images) -> {
            Int2IntMap mapped = this.replacements.get(font);
            images.keySet().forEach((int code) -> {
                this.imageCharacters.set(code);
                if (mapped != null && mapped.containsKey(code)) {
                    this.imageCharacters.set(mapped.get(code));
                }
            });
        });
    }

    public Map<String, Int2IntMap> replacements() {
        return this.replacements;
    }

    @Nullable
    public ContainerTitleLayout layout() {
        return this.layout;
    }

    public FontData.Font font(String id) {
        return this.data.font(id);
    }

    public boolean hasImages() {
        return !this.data.guiImages().isEmpty();
    }

    public boolean mayContainImage(String text) {
        for (int i = 0; i < text.length();) {
            int code = text.codePointAt(i);
            if (this.imageCharacters.get(code)) {
                return true;
            }
            i += Character.charCount(code);
        }
        return false;
    }

    @Nullable
    public String image(String font, int codepoint) {
        Int2ObjectMap<String> images = this.data.guiImages().get(font);
        return images == null ? null : images.get(codepoint);
    }

    public int verticalOffset(String id) {
        return this.verticalOffsets.getOrDefault(id, 0);
    }
}
