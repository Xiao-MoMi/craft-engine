package net.momirealms.craftengine.bedrock.geyser.glyph;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import net.momirealms.craftengine.bedrock.GuiTitlePart;
import net.momirealms.craftengine.bedrock.geyser.BedrockImage;
import net.momirealms.craftengine.bedrock.text.*;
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
    private final Map<String, IntSet> chatSpaces = new HashMap<>();
    private final Map<String, CachedImage> inlineImages = new HashMap<>();
    private final BitSet inlineCharacters = new BitSet();
    private final BitSet itemSources = new BitSet();
    private final BitSet itemTargets = new BitSet();
    private final int firstItemSource;
    private final BitSet negativeSpaces = new BitSet();
    @Nullable
    private final ContainerTitleLayout layout;

    private GeyserGlyphData() {
        this.data = FontData.EMPTY;
        this.verticalOffsets = Map.of();
        this.layout = null;
        this.firstItemSource = -1;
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
                    float advance = font.getValue().advance(code, false);
                    if (advance >= 0) {
                        if (advance > 0 && Character.getType(code) == Character.PRIVATE_USE) {
                            this.chatSpaces.computeIfAbsent(font.getKey(), key -> new IntOpenHashSet()).add(code);
                        }
                        continue;
                    }
                    this.negativeSpaces.set(code);
                    this.inlineCharacters.set(code);
                }
                if (glyph.character() != code) {
                    this.replacements.computeIfAbsent(font.getKey(), key -> new Int2IntOpenHashMap()).put(code, glyph.character());
                    if (isItemGlyph(font.getValue(), code, glyph) && this.image(font.getKey(), code) == null) {
                        this.itemSources.set(code);
                        this.itemTargets.set(glyph.character());
                    }
                }
            }
        }
        this.firstItemSource = Math.min(Character.MIN_HIGH_SURROGATE, this.itemSources.nextSetBit(0));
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

    boolean hasChatSpaces() {
        return !this.chatSpaces.isEmpty();
    }

    @Nullable
    IntSet chatSpaces(String font) {
        return this.chatSpaces.get(font);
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

    public boolean hasItemGlyphs() {
        return this.firstItemSource >= 0;
    }

    public boolean hasDefaultReplacement(String text) {
        Int2IntMap defaults = this.replacements.get("minecraft:default");
        if (defaults != null) {
            for (int i = 0; i < text.length();) {
                int code = text.codePointAt(i);
                if (defaults.containsKey(code)) {
                    return true;
                }
                i += Character.charCount(code);
            }
        }
        return false;
    }

    public boolean mayNeedItemGlyphs(String text) {
        return this.mayNeedItemGlyphs(text, false);
    }

    public boolean mayNeedItemGlyphs(String text, boolean includeTargets) {
        int first = includeTargets ? 0 : this.firstItemSource;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '§') {
                i++;
                continue;
            }
            if (c < first) {
                continue;
            }
            int code = c;
            if (Character.isHighSurrogate(c)) {
                code = text.codePointAt(i);
                i += Character.charCount(code) - 1;
            }
            if (this.itemSources.get(code) || (includeTargets && this.itemTargets.get(code))) {
                return true;
            }
        }
        return false;
    }

    static boolean isItemGlyph(FontData.Font font, int code, FontGlyph glyph) {
        return glyph.visible() && glyph.character(code) != code && glyph.renderedAdvance() != FontGlyph.NATIVE_FALLBACK && !font.hudUnicode(code);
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
