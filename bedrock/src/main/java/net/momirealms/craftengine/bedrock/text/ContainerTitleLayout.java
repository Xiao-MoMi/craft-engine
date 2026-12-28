package net.momirealms.craftengine.bedrock.text;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.momirealms.craftengine.bedrock.GuiTitlePart;
import net.momirealms.craftengine.bedrock.GuiTitlePart.Shadow;

import java.util.*;

public final class ContainerTitleLayout {
    public static final int ORIGIN = 256;
    public static final String MARKER = ContainerTitleCodec.MENU_MARKER;
    public static final String NATIVE_MARKER = ContainerTitleCodec.NATIVE_MENU_MARKER;
    public static final int SPACER_FIRST = 0xE200;
    public static final int MAX_SPACER = 33;
    private static final int SPACER_BYTES = 3;
    private static final int RESET_PREFIX_BYTES = 3;
    private static final MeasuredLayout NO_LAYOUT = new MeasuredLayout(List.of(), 0);
    // Native Unicode label advances for U+0020..U+007E, measured in half pixels. Bold adds half a pixel.
    private static final byte[] UNICODE_ASCII_HALF_ADVANCES = {
            8, 3, 7, 8, 9, 9, 9, 3, 5, 5, 9, 9, 4, 8, 4, 8,
            8, 7, 8, 8, 8, 8, 8, 8, 8, 8, 4, 4, 7, 8, 7, 8,
            8, 8, 8, 8, 8, 8, 8, 8, 8, 7, 9, 8, 8, 8, 8, 8,
            8, 9, 8, 8, 9, 8, 9, 8, 8, 9, 8, 5, 8, 5, 8, 9,
            5, 8, 8, 8, 8, 8, 7, 8, 8, 7, 7, 8, 7, 9, 8, 8,
            8, 8, 8, 8, 7, 8, 8, 9, 8, 8, 8, 5, 3, 5, 9
    };
    private final FontData fonts;
    private final Map<String, BitSet> imagesAndShifts = new HashMap<>();
    private final boolean hudFonts;

    public ContainerTitleLayout(FontData fonts) {
        this.fonts = fonts;
        this.hudFonts = fonts.fonts().values().stream().anyMatch(font -> font.hudUnicode != null);
        // 经典布局判定和 Pocket 原生标题过滤共用每种字体的独立图片与位移码点。
        fonts.guiImages().forEach((id, images) -> {
            BitSet codes = new BitSet(0);
            images.keySet().forEach((int code) -> codes.set(code));
            this.imagesAndShifts.put(id, codes);
        });
        fonts.fonts().forEach((id, font) -> {
            BitSet codes = font.rendering.shifts;
            if (!codes.isEmpty()) {
                BitSet images = this.imagesAndShifts.putIfAbsent(id, codes);
                if (images != null) {
                    images.or(codes);
                }
            }
        });
    }

    public boolean hasMenuImagesOrShifts() {
        return !this.imagesAndShifts.isEmpty();
    }

    public boolean hasMenuImageOrShift(List<GuiTitlePart> parts) {
        for (int i = 0; i < parts.size(); i++) {
            GuiTitlePart part = parts.get(i);
            if (this.hasMenuImageOrShift(part.font(), part.text())) {
                return true;
            }
        }
        return false;
    }

    public boolean hasMenuImageOrShift(String font, String text) {
        BitSet codes = this.imagesAndShifts.get(font);
        if (codes == null) {
            return false;
        }
        for (int offset = 0; offset < text.length();) {
            int code = text.codePointAt(offset);
            if (codes.get(code)) {
                return true;
            }
            offset += Character.charCount(code);
        }
        return false;
    }

    public boolean hasMappedGlyph(String font, String text) {
        FontData.Font face = this.fonts.font(font);
        for (int offset = 0; offset < text.length();) {
            int code = text.codePointAt(offset);
            FontGlyph glyph = face.glyph(code);
            if (glyph != null && glyph.visible() && glyph.character(code) != code) {
                return true;
            }
            offset += Character.charCount(code);
        }
        return false;
    }

    public boolean hasMenuImage(List<GuiTitlePart> parts, boolean includeAtlas) {
        for (GuiTitlePart part : parts) {
            Int2ObjectMap<String> images = this.fonts.guiImages().get(part.font());
            if (images == null && !includeAtlas) {
                continue;
            }
            FontData.Font font = this.fonts.font(part.font());
            for (int offset = 0; offset < part.text().length();) {
                int code = part.text().codePointAt(offset);
                FontGlyph glyph = includeAtlas ? font.glyph(code) : null;
                if ((images != null && images.containsKey(code)) || (glyph != null && glyph.usesAtlas(code))) {
                    return true;
                }
                offset += Character.charCount(code);
            }
        }
        return false;
    }

    public String nativeTitleText(GuiTitlePart part) {
        String text = part.text();
        BitSet codes = this.imagesAndShifts.get(part.font());
        if (codes == null) {
            return text;
        }
        StringBuilder result = null;
        for (int offset = 0; offset < text.length();) {
            int code = text.codePointAt(offset);
            if (codes.get(code)) {
                if (result == null) {
                    result = new StringBuilder(text.length()).append(text, 0, offset);
                }
            } else if (result != null) {
                result.appendCodePoint(code);
            }
            offset += Character.charCount(code);
        }
        return result == null ? text : result.toString();
    }

    public MeasuredLayout positioned(List<GuiTitlePart> parts, Map<String, Integer> offsets, boolean force) {
        return this.positioned(parts, offsets, force, true);
    }

    public MeasuredLayout positioned(List<GuiTitlePart> parts, Map<String, Integer> offsets, boolean force, boolean defaultShadow) {
        Shadow opposite = defaultShadow ? Shadow.OFF : Shadow.ON;
        if (parts.isEmpty() || (!force && !this.requiresLayout(parts, Target.POSITIONED, offsets, opposite))) {
            return NO_LAYOUT;
        }
        return this.layoutWithWidth(parts, Target.POSITIONED, offsets, opposite);
    }

    public MeasuredLayout layoutBossBar(List<GuiTitlePart> parts, Map<String, Integer> fontBaselines) {
        if (!this.requiresLayout(parts, Target.BOSS_BAR, fontBaselines, Shadow.OFF)) {
            return NO_LAYOUT;
        }
        return this.layoutWithWidth(parts, Target.BOSS_BAR, fontBaselines, Shadow.OFF);
    }

    public MeasuredLayout layoutTooltipName(List<GuiTitlePart> parts, Map<String, Integer> fontBaselines) {
        return this.layoutWithWidth(parts, Target.TOOLTIP_NAME, fontBaselines, Shadow.OFF);
    }

    public MeasuredLayout layoutMenu(List<GuiTitlePart> parts, Map<String, Integer> fontBaselines) {
        FontData.Font defaultFont = this.fonts.font("minecraft:default");
        for (int i = 0; i < parts.size(); i++) {
            GuiTitlePart part = parts.get(i);
            if (this.requiresMenuLayout(part, fontBaselines.get(part.font()), defaultFont)) {
                return this.layoutWithWidth(parts, Target.MENU, fontBaselines, Shadow.ON);
            }
        }
        return NO_LAYOUT;
    }

    private boolean requiresMenuLayout(GuiTitlePart part, Integer baseline, FontData.Font defaultFont) {
        FontData.Font font = this.fonts.font(part.font());
        String text = part.text();
        if (part.shadow() == Shadow.ON || (baseline != null && (baseline != 0 || font != defaultFont))) {
            return !text.isEmpty();
        }
        if (font == defaultFont) {
            return this.hasMenuImageOrShift(part.font(), text);
        }
        BitSet codes = this.imagesAndShifts.get(part.font());
        boolean bold = (part.decorations() & 2) != 0;
        for (int offset = 0; offset < text.length();) {
            int code = text.codePointAt(offset);
            offset += Character.charCount(code);
            if (codes != null && codes.get(code)) {
                return true;
            }
            // GLYPH 由原有字体映射绘制，不能把图标本身的宽度当作文字字宽差异。
            if (font.rendering.glyphImages.get(code)) {
                continue;
            }
            FontGlyph glyph = font.glyph(code);
            if (glyph != null && !glyph.visible()) {
                continue;
            }
            boolean unicode = font.hudUnicode(code);
            if (glyph == null && !unicode && !font.nativeFallback) {
                continue;
            }
            if (unicode != defaultFont.hudUnicode(code) || font.advance(code, bold) != defaultFont.advance(code, bold)) {
                return true;
            }
        }
        return false;
    }

    private MeasuredLayout layoutWithWidth(List<GuiTitlePart> parts, Target target, Map<String, Integer> fontBaselines, Shadow opposite) {
        List<Layer> layers = new ArrayList<>();
        FontData.Font defaultFont = this.fonts.font("minecraft:default");
        int remainingBytes = ContainerTitleCodec.MAX_BYTES;
        // Java 光标允许负间距回退；每个基岩图层的光标只能通过间距字符向右移动。
        double javaCursor = ORIGIN;
        double width = 0;
        for (int partIndex = 0; partIndex < parts.size(); partIndex++) {
            GuiTitlePart part = parts.get(partIndex);
            int baseline = fontBaselines.getOrDefault(part.font(), 0);
            boolean shadowOverride = part.shadow() == opposite;
            FontData.Font font = this.fonts.font(part.font());
            boolean allowMissingGlyph = target == Target.MENU || font.nativeFallback || "minecraft:default".equals(part.font()) || fontBaselines.containsKey(part.font());
            int boldAdvance = (part.decorations() & 2) != 0 ? 1 : 0;
            Int2ObjectMap<String> images = this.fonts.guiImages().get(part.font());
            for (int offset = 0; offset < part.text().length();) {
                int codepoint = part.text().codePointAt(offset);
                offset += Character.charCount(codepoint);
                String image = images == null ? null : images.get(codepoint);
                if (image != null) {
                    double position = Math.rint(2 * javaCursor) * 0.5;
                    float advance = font.advance(codepoint, boldAdvance != 0);
                    Layer layer = new Layer(baseline, position, Face.IMAGE, shadowOverride, position, position + advance - 1);
                    layer.closeWith(new Run(GuiGlyphImage.IMAGE_RUN, image));
                    layers.add(layer);
                    javaCursor += advance;
                    width += advance;
                    remainingBytes -= ContainerTitleCodec.ENTRY_BYTES + image.length();
                    if (remainingBytes < 0) {
                        throw new UnsupportedOperationException("Title exceeds the four-digit layout table");
                    }
                    continue;
                }
                FontGlyph glyph = font.glyph(codepoint);
                boolean unicode = this.hudFonts && (font.hudUnicode(codepoint) || (codepoint == ' ' && font.hudUnicode('A')));
                // 无贴图映射的原生字符也保留 Java 度量，包括纯间距字体中穿插文字时的缺字宽度。
                if (glyph == null && (unicode || allowMissingGlyph)) {
                    glyph = FontGlyph.IDENTITY_FALLBACK;
                }
                if (glyph == null || codepoint == '\n' || codepoint == '§') {
                    throw new UnsupportedOperationException("Unknown title glyph metrics: " + part.font() + "/" + Integer.toHexString(codepoint));
                }
                if (!glyph.visible()) {
                    float advance = font.advance(codepoint, boldAdvance != 0);
                    width += advance;
                    javaCursor += advance;
                    continue;
                }
                boolean nativeFallback = glyph.renderedAdvance() == FontGlyph.NATIVE_FALLBACK;
                if (nativeFallback && !unicode) {
                    FontGlyph ordinary = defaultFont.glyph(codepoint);
                    if (ordinary != null && ordinary.character(codepoint) == codepoint && ordinary.renderedAdvance() >= 0) {
                        glyph = ordinary;
                    }
                }
                double renderedAdvance = unicode ? unicodeAdvance(codepoint, boldAdvance) : glyph.renderedAdvance() + boldAdvance;
                boolean unknownWidth = unicode ? renderedAdvance < 0 : nativeFallback && glyph.renderedAdvance() < 0;
                if (!unicode && glyph.renderedAdvance() < 0 && !unknownWidth) {
                    throw new UnsupportedOperationException("Unknown Bedrock title glyph width: " + part.font() + "/" + Integer.toHexString(codepoint));
                }
                // 用 bearing 修正落笔位置，使两端字形的可见部分对齐。
                double position = (this.hudFonts ? Math.rint(2 * javaCursor) * 0.5 : Math.rint(javaCursor)) - glyph.bearing();
                double advance = unknownWidth ? 0 : renderedAdvance;
                Face face = !this.hudFonts ? Face.LEGACY : (unicode ? Face.UNICODE : (glyph.usesAtlas(codepoint) ? Face.ATLAS : Face.DEFAULT));
                double inkStart = position + glyph.bearing();
                // 实际原生字宽未知时，以当前字符结束本层。之后的字符仍按各自的 Java 光标定位。
                double inkEnd = unknownWidth ? Double.POSITIVE_INFINITY : inkStart + advance - 1;
                Layer selected = unknownWidth ? null : findLayer(
                        layers,
                        inkStart,
                        inkEnd,
                        position,
                        baseline,
                        face,
                        shadowOverride,
                        target
                );
                if (selected == null) {
                    selected = new Layer(baseline, position, face, shadowOverride, inkStart, inkEnd);
                    layers.add(selected);
                    remainingBytes -= ContainerTitleCodec.ENTRY_BYTES;
                } else {
                    selected.addSpan(inkStart, inkEnd);
                }
                int gap = (int) (position - selected.cursor);
                // 每个可见字符至少占一字节；间距段的 §r 前缀和每个 E2 字符各占三个 UTF-8 字节。
                // 先扣除确定的开销再展开间距，格式化后的实际字节数由编码器校验。
                remainingBytes--;
                remainingBytes -= spacingBytes(gap);
                if (remainingBytes < 0) {
                    throw new UnsupportedOperationException("Title exceeds the four-digit layout table");
                }
                int character = glyph.character(codepoint);
                if (unknownWidth) {
                    selected.closeWith(new Run(partIndex, Character.toString(character)));
                } else {
                    if (gap > 0) {
                        selected.appendSpacing(gap);
                    }
                    selected.appendGlyph(partIndex, character);
                    // Geyser 会展开 BossBar 名称里的 %。将它留在图层末尾，由 HUD 补回原字符。
                    selected.closed = target == Target.BOSS_BAR && character == '%';
                    selected.cursor = position + advance;
                }
                float javaAdvance = this.hudFonts || nativeFallback ? font.advance(codepoint, boldAdvance != 0) : font.advance(codepoint, false) + boldAdvance;
                javaCursor += javaAdvance;
                width += javaAdvance;
            }
        }
        // 有自定义字形但没有可见内容时，保留一个空图层，区别于无需转换的空结果。
        int pixelWidth = (int) Math.ceil(width);
        if (layers.isEmpty()) {
            return new MeasuredLayout(List.of(List.of()), pixelWidth);
        }
        List<List<Run>> result = new ArrayList<>(layers.size());
        int[] baselines = null;
        int[] halfLeft = new int[layers.size()];
        BitSet unicodeLayers = null;
        BitSet shadowOverrides = null;
        for (Layer layer : layers) {
            halfLeft[result.size()] = (int) ((layer.start - ORIGIN) * 2);
            if (layer.face == Face.UNICODE) {
                if (unicodeLayers == null) {
                    unicodeLayers = new BitSet(layers.size());
                }
                unicodeLayers.set(result.size());
            }
            if (layer.shadowOverride) {
                if (shadowOverrides == null) {
                    shadowOverrides = new BitSet(layers.size());
                }
                shadowOverrides.set(result.size());
            }
            if (layer.baseline != 0) {
                if (baselines == null) {
                    baselines = new int[layers.size()];
                }
                baselines[result.size()] = layer.baseline;
            }
            result.add(layer.finish());
        }
        return new MeasuredLayout(result, pixelWidth, baselines, halfLeft, unicodeLayers, shadowOverrides);
    }

    private static Layer findLayer(
            List<Layer> layers,
            double inkStart,
            double inkEnd,
            double position,
            int baseline,
            Face face,
            boolean shadowOverride,
            Target target
    ) {
        // 从顶层向下找到最低的可用层。遇到相交字形就停止，保持负间距回退时的遮盖顺序。
        Layer candidate = null;
        // 原生文字标签混入私用区间距字符可能切换整层字体。
        // 手持提示和铁砧直接读取名称。只合并相邻文字，避免改变字序或把布局间距写进改名结果。
        boolean ordered = target == Target.TOOLTIP_NAME;
        boolean canPad = !ordered && (face == Face.LEGACY || face == Face.ATLAS);
        int first = ordered ? Math.max(0, layers.size() - 1) : 0;
        for (int i = layers.size() - 1; i >= first; i--) {
            Layer layer = layers.get(i);
            if (layer.intersects(inkStart, inkEnd)) {
                break;
            }
            if (layer.closed || layer.face != face || layer.baseline != baseline || layer.shadowOverride != shadowOverride) {
                continue;
            }
            double gap = position - layer.cursor;
            if (gap == 0 || (canPad && gap >= 2 && gap == Math.rint(gap))) {
                candidate = layer;
            }
        }
        return candidate;
    }

    public static void appendSpacers(StringBuilder text, int gap) {
        while (gap > 0) {
            int step = Math.min(gap, MAX_SPACER);
            // 没有 1 像素间距字符，当前步少走 1 像素，让最后一步至少为 2 像素。
            if (gap - step == 1) {
                step--;
            }
            text.appendCodePoint(SPACER_FIRST + step - 2);
            gap -= step;
        }
    }

    private static int spacingBytes(int gap) {
        return gap == 0 ? 0 : RESET_PREFIX_BYTES + Math.ceilDiv(gap, MAX_SPACER) * SPACER_BYTES;
    }

    private static double unicodeAdvance(int codepoint, int bold) {
        return codepoint >= ' ' && codepoint <= '~' ? (UNICODE_ASCII_HALF_ADVANCES[codepoint - ' '] + bold) * 0.5 : -1;
    }

    private boolean requiresLayout(List<GuiTitlePart> parts, Target target, Map<String, Integer> fontBaselines, Shadow opposite) {
        for (GuiTitlePart part : parts) {
            if (!part.text().isEmpty() && (part.shadow() == opposite || fontBaselines.containsKey(part.font()))) {
                return true;
            }
            FontData.Font font = this.fonts.font(part.font());
            Int2ObjectMap<String> images = this.fonts.guiImages().get(part.font());
            if (images == null && !this.hudFonts && !font.hasRendering()) {
                continue;
            }
            for (int offset = 0; offset < part.text().length();) {
                int codepoint = part.text().codePointAt(offset);
                offset += Character.charCount(codepoint);
                if ((images != null && images.containsKey(codepoint)) || (this.hudFonts && font.hudUnicode(codepoint))) {
                    return true;
                }
                FontGlyph glyph = font.glyph(codepoint);
                if (glyph == null) {
                    if (font.nativeFallback) {
                        return true;
                    }
                    continue;
                }
                boolean required = switch (target) {
                    case MENU, POSITIONED, TOOLTIP_NAME -> glyph.character(codepoint) != codepoint || glyph.renderedAdvance() == FontGlyph.NATIVE_FALLBACK;
                    case BOSS_BAR -> {
                        float advance = font.advance(codepoint, false);
                        yield (this.hudFonts && glyph.character(codepoint) != codepoint) || advance < 0 || (!glyph.visible() && advance > 0) || glyph.renderedAdvance() == FontGlyph.NATIVE_FALLBACK;
                    }
                };
                if (required) {
                    return true;
                }
            }
        }
        return false;
    }

    public record MeasuredLayout(List<List<Run>> layers, int width, int[] baselines, int[] halfLeft, BitSet unicodeLayers, BitSet shadowOverrides) {
        private MeasuredLayout(List<List<Run>> layers, int width) {
            this(layers, width, null, null, null, null);
        }

        public boolean unicode(int layer) {
            return this.unicodeLayers != null && this.unicodeLayers.get(layer);
        }

        public boolean shadowOverride(int layer) {
            return this.shadowOverrides != null && this.shadowOverrides.get(layer);
        }
    }

    // part 是原始标题片段的索引，-1 表示不继承片段样式的间距文本。
    public record Run(int part, String text) {
        public boolean image() {
            return this.part == GuiGlyphImage.IMAGE_RUN;
        }
    }

    private enum Target {
        MENU, POSITIONED, BOSS_BAR, TOOLTIP_NAME
    }

    private enum Face {
        LEGACY, DEFAULT, UNICODE, ATLAS, IMAGE
    }

    private static final class Layer {
        private final int baseline;
        private final double start;
        private final Face face;
        private final boolean shadowOverride;
        private List<Run> runs;
        private double[] spans;
        private int spanSize;
        private double minimumInkStart;
        private double maximumInkEnd;
        private StringBuilder text;
        private int part;
        private double cursor;
        private boolean closed;

        private Layer(int baseline, double start, Face face, boolean shadowOverride, double inkStart, double inkEnd) {
            this.baseline = baseline;
            this.start = start;
            this.face = face;
            this.shadowOverride = shadowOverride;
            this.cursor = start;
            this.minimumInkStart = inkStart;
            this.maximumInkEnd = inkEnd;
        }

        private void addSpan(double start, double end) {
            // 单字层的边界就是它的唯一区间；第二个字形到来时才需要记录各自的区间。
            if (this.spans == null) {
                this.spans = new double[16];
                this.spans[0] = this.minimumInkStart;
                this.spans[1] = this.maximumInkEnd;
                this.spanSize = 2;
            } else if (this.spanSize == this.spans.length) {
                this.spans = Arrays.copyOf(this.spans, this.spans.length * 2);
            }
            this.spans[this.spanSize++] = start;
            this.spans[this.spanSize++] = end;
            this.minimumInkStart = Math.min(this.minimumInkStart, start);
            this.maximumInkEnd = Math.max(this.maximumInkEnd, end);
        }

        private boolean intersects(double start, double end) {
            if (this.spans == null) {
                return start < this.maximumInkEnd && end > this.minimumInkStart;
            }
            // 常规文本向右追加时，字形位于已有区间之外，无需逐个检查之前的字形。
            if (start >= this.maximumInkEnd || end <= this.minimumInkStart) {
                return false;
            }
            // 包围范围内仍可能有空隙，必须检查实际区间，不能仅凭整体范围判断重叠。
            for (int i = this.spanSize - 2; i >= 0; i -= 2) {
                if (start < this.spans[i + 1] && end > this.spans[i]) {
                    return true;
                }
            }
            return false;
        }

        private void closeWith(Run run) {
            this.runs = List.of(run);
            this.closed = true;
        }

        private void appendSpacing(int gap) {
            this.selectPart(-1);
            appendSpacers(this.text, gap);
        }

        private void appendGlyph(int part, int codepoint) {
            this.selectPart(part);
            this.text.appendCodePoint(codepoint);
        }

        private void selectPart(int part) {
            // 同一片段直接累积，切换片段时才创建 Run，避免逐字符复制已有文本。
            if (this.text == null) {
                this.text = new StringBuilder();
            } else if (this.part != part) {
                if (this.runs == null) {
                    this.runs = new ArrayList<>(2);
                }
                this.runs.add(new Run(this.part, this.text.toString()));
                this.text.setLength(0);
            }
            this.part = part;
        }

        private List<Run> finish() {
            if (this.text == null) {
                return this.runs;
            }
            Run last = new Run(this.part, this.text.toString());
            if (this.runs == null) {
                return List.of(last);
            }
            this.runs.add(last);
            return this.runs;
        }
    }
}
