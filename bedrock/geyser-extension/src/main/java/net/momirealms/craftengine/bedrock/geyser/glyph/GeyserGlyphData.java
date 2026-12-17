package net.momirealms.craftengine.bedrock.geyser.glyph;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import net.momirealms.craftengine.bedrock.GuiTitlePart;
import net.momirealms.craftengine.bedrock.geyser.BedrockImage;
import net.momirealms.craftengine.bedrock.text.ContainerTitleLayout;
import net.momirealms.craftengine.bedrock.text.FontData;
import net.momirealms.craftengine.bedrock.text.FontGlyph;
import net.momirealms.craftengine.bedrock.text.GuiGlyphImage;
import net.momirealms.craftengine.bedrock.text.InlineIcon;
import org.jetbrains.annotations.Nullable;

import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class GeyserGlyphData {
    public static final GeyserGlyphData EMPTY = new GeyserGlyphData();
    private final FontData data;
    private final Map<String, Integer> verticalOffsets;
    private final Map<String, Int2IntMap> replacements = new HashMap<>();
    private final Map<String, CachedImage> inlineImages = new HashMap<>();
    private final BitSet inlineCharacters = new BitSet();
    private final BitSet negativeSpaces = new BitSet();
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
                if (!glyph.visible()) {
                    if (font.getValue().advance(code, false) >= 0) {
                        continue;
                    }
                    this.negativeSpaces.set(code);
                    this.inlineCharacters.set(code);
                }
                if (glyph.character() != code) {
                    this.replacements.computeIfAbsent(font.getKey(), key -> new Int2IntOpenHashMap()).put(code, glyph.character());
                }
            }
        }
        data.guiImages().forEach((font, images) -> {
            Int2IntMap mapped = this.replacements.get(font);
            Int2ObjectMaps.fastForEach(images, entry -> {
                int code = entry.getIntKey();
                this.inlineImages.computeIfAbsent(entry.getValue(), CachedImage::of);
                this.inlineCharacters.set(code);
                if (mapped != null && mapped.containsKey(code)) {
                    this.inlineCharacters.set(mapped.get(code));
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

    public boolean hasNegativeSpaces() {
        return !this.negativeSpaces.isEmpty();
    }

    public boolean hasNegativeAdvance(List<GuiTitlePart> parts) {
        for (GuiTitlePart part : parts) {
            String text = part.text();
            for (int i = 0; i < text.length();) {
                int code = text.codePointAt(i);
                if (this.negativeSpaces.get(code) && this.font(part.font()).advance(code, (part.decorations() & 2) != 0) < 0) {
                    return true;
                }
                i += Character.charCount(code);
            }
        }
        return false;
    }

    public boolean mayNeedInlineLayout(String text) {
        for (int i = 0; i < text.length();) {
            int code = text.codePointAt(i);
            if (this.inlineCharacters.get(code)) {
                return true;
            }
            i += Character.charCount(code);
        }
        return false;
    }

    @Nullable
    public String image(String font, int codepoint) {
        Int2ObjectMap<String> images = this.images(font);
        return images == null ? null : images.get(codepoint);
    }

    public InlineIcon.Image inlineImage(String descriptor) {
        CachedImage image = this.inlineImages.get(descriptor);
        return image == null ? InlineIcon.Image.of(descriptor) : image.inline();
    }

    @Nullable
    public BedrockImage bedrockImage(String font, int codepoint) {
        String descriptor = this.image(font, codepoint);
        return descriptor == null ? null : this.inlineImages.get(descriptor).bedrock();
    }

    private record CachedImage(InlineIcon.Image inline, BedrockImage bedrock) {
        private static CachedImage of(String descriptor) {
            InlineIcon.Image inline = InlineIcon.Image.of(descriptor);
            BedrockImage bedrock = new BedrockImage(GuiGlyphImage.texture(descriptor), inline.width(), inline.height(), inline.ascent());
            return new CachedImage(inline, bedrock);
        }
    }

    @Nullable
    Int2ObjectMap<String> images(String font) {
        return this.data.guiImages().get(font);
    }

    public int verticalOffset(String id) {
        return this.verticalOffsets.getOrDefault(id, 0);
    }

    public Map<String, Integer> verticalOffsets() {
        return this.verticalOffsets;
    }
}
