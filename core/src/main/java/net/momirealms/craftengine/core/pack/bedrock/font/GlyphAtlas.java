package net.momirealms.craftengine.core.pack.bedrock.font;

import it.unimi.dsi.fastutil.ints.*;
import net.momirealms.craftengine.bedrock.text.FontData;
import net.momirealms.craftengine.bedrock.text.FontGlyph;
import net.momirealms.craftengine.core.font.BedrockImageRenderMode;
import net.momirealms.craftengine.core.plugin.locale.TranslationManager;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

final class GlyphAtlas {
    private static final int FIRST_BITMAP_PAGE = 0xE3;
    private static final int LAST_BITMAP_PAGE = 0xF8;

    private final Map<Glyph, FontGlyph> allocations = new HashMap<>();
    private final Map<Glyph, GlyphMetrics> metrics = new HashMap<>();
    private final Set<Glyph> unsupported = new HashSet<>();
    private final List<GlyphPage> pages = new ArrayList<>();

    private static FontGlyph spaceGlyph(int codepoint, float advance) {
        boolean ordinarySpace = codepoint == ' ' && advance == 4;
        return new FontGlyph(ordinarySpace ? ' ' : -1, ordinarySpace ? 4 : 0, 0);
    }

    private static FontGlyph nativeGlyph(int codepoint, Glyph glyph) {
        int advance = glyph.nativeText() && glyph.image() != null ? (int) glyph.advance() : FontGlyph.NATIVE_FALLBACK;
        return advance == FontGlyph.NATIVE_FALLBACK ? FontGlyph.IDENTITY_FALLBACK : new FontGlyph(codepoint, advance, 0);
    }

    FontData.Font allocateFont(Key font, Int2ObjectMap<Glyph> glyphs, Int2ObjectMap<BedrockImageRenderMode> modes, boolean nativeFont, boolean excluded) {
        FontData.Rendering result = new FontData.Rendering();
        BitSet unicode = new BitSet();
        IntArrayList codepoints = new IntArrayList();
        Int2ObjectMaps.fastForEach(glyphs, entry -> {
            Glyph glyph = entry.getValue();
            int code = entry.getIntKey();
            // 原生 Unicode 不占图集，偏移字体只需在回退位图中保留码点，无需参与排序。
            if (glyph.unicode() && glyph.nativeText() && glyph.image() == null) {
                unicode.set(code);
                if (nativeFont) {
                    result.put(code, FontGlyph.IDENTITY_FALLBACK);
                }
            } else {
                codepoints.add(code);
            }
        });
        IntArrays.quickSort(codepoints.elements(), 0, codepoints.size());
        boolean allocate = this.prepareBitmaps(font, codepoints, glyphs, modes, nativeFont);
        if (!allocate) {
            TranslationManager.warn("resource_pack.bedrock.font.capacity", font.asString());
        }
        for (int i = 0; i < codepoints.size(); i++) {
            int code = codepoints.getInt(i);
            Glyph glyph = glyphs.get(code);
            BedrockImageRenderMode mode = modes.get(code);
            FontGlyph mapped = this.mapGlyph(code, glyph, mode, nativeFont, allocate);
            if (mapped != null) {
                result.put(code, mapped);
                if (mode == BedrockImageRenderMode.GLYPH) {
                    result.markGlyphImage(code);
                } else if (!mapped.visible() && glyph.isShift(code)) {
                    result.markShift(code);
                }
            }
            if (glyph.unicode() && (mapped == null || (mapped.character(code) == code && mapped.bearing() == 0))) {
                unicode.set(code);
            }
        }
        return FontData.Font.of(
                glyphs,
                Glyph::advance,
                Glyph::boldOffset,
                result,
                unicode,
                excluded
        );
    }

    @Nullable
    private FontGlyph mapGlyph(int code, Glyph glyph, @Nullable BedrockImageRenderMode mode, boolean nativeFont, boolean allocate) {
        if (nativeFont && mode != BedrockImageRenderMode.BOTH) {
            return glyph.advanceOnly() ? spaceGlyph(code, glyph.advance()) : nativeGlyph(code, glyph);
        }
        if (mode == BedrockImageRenderMode.IMAGE) {
            return FontGlyph.IDENTITY_FALLBACK;
        }
        if (glyph.nativeText()) {
            return nativeGlyph(code, glyph);
        }
        if (glyph.advanceOnly()) {
            return spaceGlyph(code, glyph.advance());
        }
        if (!allocate) {
            return this.allocations.getOrDefault(glyph, FontGlyph.IDENTITY_FALLBACK);
        }
        return this.unsupported.contains(glyph) ? null : this.allocateBitmap(glyph);
    }

    private boolean prepareBitmaps(Key font, IntArrayList codepoints, Int2ObjectMap<Glyph> glyphs, Int2ObjectMap<BedrockImageRenderMode> modes, boolean nativeFont) {
        // 偏移字体只给双用途图标分配图集码位。
        if (nativeFont && !modes.containsValue(BedrockImageRenderMode.BOTH)) {
            return true;
        }
        Set<Glyph> pending = new LinkedHashSet<>();
        for (int i = 0; i < codepoints.size(); i++) {
            int code = codepoints.getInt(i);
            Glyph glyph = glyphs.get(code);
            if (glyph.nativeText() || glyph.advanceOnly()) {
                continue;
            }
            BedrockImageRenderMode mode = modes.get(code);
            if (nativeFont ? mode != BedrockImageRenderMode.BOTH : mode == BedrockImageRenderMode.IMAGE) {
                continue;
            }
            if (this.allocations.containsKey(glyph) || this.unsupported.contains(glyph)) {
                continue;
            }
            // 测量结果跨字体复用，同一字形只计一次容量，测量失败也只告警一次。
            if (!this.metrics.containsKey(glyph)) {
                try {
                    this.metrics.put(glyph, GlyphMetrics.measure(glyph));
                } catch (UnsupportedOperationException exception) {
                    this.unsupported.add(glyph);
                    TranslationManager.warn("resource_pack.bedrock.font.glyph", font.asString(), Integer.toHexString(code), exception.getLocalizedMessage());
                    continue;
                }
            }
            pending.add(glyph);
        }
        // 整套字体通过容量检查后才占用槽位。
        return pending.isEmpty() || this.hasRoomFor(pending);
    }

    private boolean hasRoomFor(Set<Glyph> pending) {
        // 同一页的格子尺寸固定，只能复用相同尺寸的空槽。这里模拟分配，不修改实际页。
        Int2IntOpenHashMap freeSlots = new Int2IntOpenHashMap();
        for (GlyphPage page : this.pages) {
            freeSlots.addTo(page.cellSize(), page.remainingSlots());
        }
        int nextPage = FIRST_BITMAP_PAGE + this.pages.size();
        for (Glyph glyph : pending) {
            int cellSize = this.metrics.get(glyph).cellSize();
            int available = freeSlots.get(cellSize);
            if (available == 0) {
                if (nextPage > LAST_BITMAP_PAGE) {
                    return false;
                }
                nextPage++;
                available = GlyphPage.CELLS_PER_PAGE;
            }
            freeSlots.put(cellSize, available - 1);
        }
        return true;
    }

    private FontGlyph allocateBitmap(Glyph glyph) {
        FontGlyph existing = this.allocations.get(glyph);
        if (existing != null) {
            return existing;
        }
        GlyphMetrics metrics = this.metrics.get(glyph);
        GlyphPage page = this.pageWithFreeSlot(metrics.cellSize());
        FontGlyph allocation = new FontGlyph(page.add(glyph, metrics), metrics.advance(), 1);
        this.allocations.put(glyph, allocation);
        return allocation;
    }

    private GlyphPage pageWithFreeSlot(int cellSize) {
        for (GlyphPage page : this.pages) {
            if (page.cellSize() == cellSize && page.remainingSlots() > 0) {
                return page;
            }
        }
        GlyphPage page = new GlyphPage(FIRST_BITMAP_PAGE + this.pages.size(), cellSize);
        this.pages.add(page);
        return page;
    }

    void writePages(Path directory) throws IOException {
        for (GlyphPage page : this.pages) {
            page.write(directory);
        }
    }
}
