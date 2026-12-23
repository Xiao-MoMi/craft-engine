package net.momirealms.craftengine.bedrock.geyser.entity.display.text;

import net.momirealms.craftengine.bedrock.GuiTitlePart;
import net.momirealms.craftengine.bedrock.geyser.glyph.GeyserGlyphData;
import net.momirealms.craftengine.bedrock.geyser.glyph.GeyserGlyphSerializer;
import net.momirealms.craftengine.bedrock.geyser.text.GeyserTextParts;
import net.momirealms.craftengine.bedrock.text.ContainerTitleLayout;
import net.momirealms.craftengine.bedrock.text.FontData;
import net.momirealms.craftengine.bedrock.text.FontGlyph;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public record DisplayTextLayout(List<Line> lines, int width) {
    private static final String DEFAULT_FONT = "minecraft:default";
    private static final String JAVA_FORMATS = "0123456789abcdefklmnor";
    private static final int[] JAVA_COLORS = {
            0, 0x0000aa, 0x00aa00, 0x00aaaa, 0xaa0000, 0xaa00aa, 0xffaa00, 0xaaaaaa,
            0x555555, 0x5555ff, 0x55ff55, 0x55ffff, 0xff5555, 0xff55ff, 0xffff55, 0xffffff
    };

    record FormattedParts(List<GuiTitlePart> parts, boolean trailingFormat) {
    }

    static FormattedParts expandFormatting(List<GuiTitlePart> parts) {
        GuiTitlePart.Builder expanded = null;
        boolean trailingFormat = false;
        for (int i = 0; i < parts.size(); i++) {
            GuiTitlePart part = parts.get(i);
            String text = part.text();
            if (text.isEmpty()) {
                continue;
            }
            int marker = text.indexOf('§');
            if (marker < 0) {
                trailingFormat = false;
                if (expanded != null) {
                    expanded.addComponent(part);
                }
                continue;
            }
            if (expanded == null) {
                expanded = new GuiTitlePart.Builder(new ArrayList<>(parts.subList(0, i)));
            }
            String font = part.font();
            int color = part.color();
            int decorations = part.decorations();
            int start = 0;
            while (marker >= 0) {
                expanded.append(font, text.substring(start, marker), color, decorations);
                start = Math.min(text.length(), marker + 2);
                if (marker + 1 < text.length()) {
                    int format = JAVA_FORMATS.indexOf(Character.toLowerCase(text.charAt(marker + 1)));
                    if (format >= 0 && format < 16) {
                        color = JAVA_COLORS[format];
                        decorations = 0;
                    } else if (format >= 16 && format < 21) {
                        decorations |= 1 << (format - 16);
                    } else if (format == 21) {
                        font = DEFAULT_FONT;
                        color = 0xffffff;
                        decorations = 0;
                    }
                }
                marker = text.indexOf('§', start);
            }
            trailingFormat = start == text.length();
            expanded.append(font, text.substring(start), color, decorations);
        }
        return new FormattedParts(expanded == null ? parts : expanded.finish(), trailingFormat);
    }

    static DisplayTextLayout wrap(List<GuiTitlePart> source, GeyserGlyphData glyphs, int maxWidth, String locale, boolean splitFonts) {
        FormattedParts formatted = expandFormatting(source);
        List<GuiTitlePart> parts = formatted.parts();
        if (parts.size() == 1) {
            GuiTitlePart part = parts.getFirst();
            if (part.font().equals(DEFAULT_FONT) && glyphs.verticalOffset(DEFAULT_FONT) == 0 && part.color() == 0xffffff && part.decorations() == 0) {
                DisplayTextLayout plain = wrapPlain(part.text(), glyphs.font(DEFAULT_FONT), maxWidth, formatted.trailingFormat(), splitFonts);
                if (plain != null) {
                    return plain;
                }
            }
        }
        StringBuilder text = new StringBuilder();
        int[] partStarts = new int[parts.size() + 1];
        for (int index = 0; index < parts.size(); index++) {
            text.append(parts.get(index).text());
            partStarts[index + 1] = text.length();
        }
        float[] advances = new float[text.length()];
        for (int partIndex = 0; partIndex < parts.size(); partIndex++) {
            GuiTitlePart part = parts.get(partIndex);
            FontData.Font font = glyphs.font(part.font());
            boolean bold = (part.decorations() & 2) != 0;
            for (int index = partStarts[partIndex]; index < partStarts[partIndex + 1];) {
                int codepoint = part.text().codePointAt(index - partStarts[partIndex]);
                if (codepoint >= Character.MIN_SURROGATE && codepoint <= Character.MAX_SURROGATE) {
                    codepoint = 0xfffd;
                    text.setCharAt(index, (char) codepoint);
                }
                if (codepoint != '\n') {
                    advances[index] = font.advance(codepoint, bold);
                }
                index += Character.charCount(codepoint);
            }
        }
        StyledLines contents = new StyledLines(
                parts,
                partStarts,
                advances,
                glyphs,
                locale,
                splitFonts
        );
        return split(text, (index, codepoint) -> advances[index], maxWidth, formatted.trailingFormat(), contents);
    }

    @FunctionalInterface
    private interface LineText {
        Line slice(int start, int end, float width);
    }

    @Nullable
    private static DisplayTextLayout wrapPlain(String text, FontData.Font font, int maxWidth, boolean trailingFormat, boolean splitFonts) {
        boolean ascii = true;
        boolean hasRendering = font.hasRendering();
        for (int index = 0; index < text.length();) {
            int code = text.codePointAt(index);
            index += Character.charCount(code);
            if (code == '\n') {
                continue;
            }
            if (code < ' ' || (code >= Character.MIN_SURROGATE && code <= Character.MAX_SURROGATE)) {
                return null;
            }
            ascii &= code <= '~';
            if (hasRendering) {
                FontGlyph glyph = font.glyph(code);
                if (glyph != null && (glyph.character(code) != code || (glyph.renderedAdvance() >= 0 && glyph.renderedAdvance() != font.advance(code, false)))) {
                    return null;
                }
            }
        }
        if (ascii) {
            return split(text, (index, code) -> font.advance(code, false), maxWidth, trailingFormat, (start, end, width) -> new Line(text.substring(start, end), width, BedrockTextFont.BITMAP));
        }
        return splitPlain(text, maxWidth, font, trailingFormat, splitFonts);
    }

    @FunctionalInterface
    private interface Advance {
        float at(int index, int codepoint);
    }

    @FunctionalInterface
    private interface TextSlice {
        String get(int start, int end);
    }

    private static DisplayTextLayout splitPlain(String text, int maxWidth, FontData.Font font, boolean trailingFormat, boolean splitFonts) {
        Advance advances = (index, codepoint) -> font.advance(codepoint, false);
        return splitNative(
                text,
                advances,
                maxWidth,
                trailingFormat,
                splitFonts,
                text::substring
        );
    }

    private static DisplayTextLayout splitNative(
            String text,
            Advance advances,
            int maxWidth,
            boolean trailingFormat,
            boolean splitFonts,
            TextSlice contents
    ) {
        return split(text, advances, maxWidth, trailingFormat, (start, end, width) -> {
            List<Piece> pieces = null;
            BedrockTextFont current = BedrockTextFont.UNSET;
            int first = start;
            float left = -width * 0.5f;
            float cursor = left;
            for (int index = start; index < end;) {
                int code = text.codePointAt(index);
                BedrockTextFont next = BedrockTextFont.of(code);
                if (splitFonts && current.breaksBefore(next)) {
                    if (pieces == null) {
                        pieces = new ArrayList<>();
                    }
                    pieces.add(new Piece(contents.get(first, index), (left + cursor) * 0.5f, 0, current));
                    left = cursor;
                    first = index;
                    current = next;
                } else {
                    current = current.include(next);
                }
                cursor += advances.at(index, code);
                index += Character.charCount(code);
            }
            if (pieces == null) {
                return new Line(contents.get(start, end), width, current);
            }
            pieces.add(new Piece(contents.get(first, end), (left + cursor) * 0.5f, 0, current));
            return new Line(pieces, width);
        });
    }

    private static DisplayTextLayout split(CharSequence text, Advance advances, int maxWidth, boolean trailingFormat, LineText contents) {
        List<Line> lines = new ArrayList<>();
        int maximum = 0;
        int start = 0;
        maxWidth = Math.max(1, maxWidth);
        while (start < text.length()) {
            int end = start;
            int next = text.length() + 1;
            int lastSpace = -1;
            float width = 0;
            float widthAtSpace = 0;
            boolean hasWidth = false;
            while (end < text.length()) {
                int codepoint = Character.codePointAt(text, end);
                if (codepoint == '\n') {
                    next = end + 1;
                    break;
                }
                if (codepoint == ' ') {
                    lastSpace = end;
                    widthAtSpace = width;
                }
                float advance = advances.at(end, codepoint);
                if (hasWidth && width + advance > maxWidth) {
                    if (lastSpace >= start) {
                        end = lastSpace;
                        width = widthAtSpace;
                        next = end + 1;
                    } else {
                        next = end;
                    }
                    break;
                }
                width += advance;
                hasWidth |= advance != 0;
                end += Character.charCount(codepoint);
            }
            Line line = contents.slice(start, end, Math.max(0, width));
            lines.add(line);
            maximum = Math.max(maximum, line.width());
            start = next;
        }
        // 原版保留显式换行或未消费格式码产生的空尾行，自动换行吞掉的末尾空格不产生新行。
        if (start == text.length() && (trailingFormat || (!text.isEmpty() && text.charAt(start - 1) == '\n'))) {
            lines.add(new Line("", 0, BedrockTextFont.UNSET));
        }
        return new DisplayTextLayout(lines, maximum);
    }

    private static final class StyledLines implements LineText {
        private final List<GuiTitlePart> parts;
        private final int[] starts;
        private final float[] advances;
        private final GeyserGlyphData fonts;
        private final String locale;
        private final boolean splitFonts;
        private final GuiTitlePart.Builder run = new GuiTitlePart.Builder(new ArrayList<>());
        private int firstPart;
        private List<Piece> pieces;
        private BedrockTextFont current;
        private int baseline;
        private float left;
        private float rendered;
        private float gap;

        private StyledLines(
                List<GuiTitlePart> parts,
                int[] starts,
                float[] advances,
                GeyserGlyphData fonts,
                String locale,
                boolean splitFonts
        ) {
            this.parts = parts;
            this.starts = starts;
            this.advances = advances;
            this.fonts = fonts;
            this.locale = locale;
            this.splitFonts = splitFonts;
        }

        @Override
        public Line slice(int start, int end, float width) {
            this.pieces = null;
            this.current = BedrockTextFont.UNSET;
            this.baseline = 0;
            this.left = -width * 0.5f;
            this.rendered = 0;
            this.gap = 0;
            while (this.firstPart < this.parts.size() && this.starts[this.firstPart + 1] <= start) {
                this.firstPart++;
            }
            for (int index = this.firstPart; index < this.parts.size() && this.starts[index] < end; index++) {
                GuiTitlePart part = this.parts.get(index);
                int origin = this.starts[index];
                this.append(part, origin, Math.max(0, start - origin), Math.min(part.text().length(), end - origin));
            }
            if (this.pieces == null && (this.gap == 0 || this.canPad(BedrockTextFont.UNSET))) {
                if (this.gap != 0) {
                    this.pad();
                }
                return new Line(this.serializeRun(), width, this.current);
            }
            this.flush();
            return new Line(this.pieces, width);
        }

        private void append(GuiTitlePart part, int origin, int from, int to) {
            FontData.Font font = this.fonts.font(part.font());
            int offset = this.fonts.verticalOffset(part.font());
            boolean bold = (part.decorations() & 2) != 0;
            String text = part.text();
            int slice = from;
            for (int i = from; i < to;) {
                int code = text.codePointAt(i);
                int next = i + Character.charCount(code);
                FontGlyph glyph = font.glyph(code);
                float advance = this.advances[origin + i];
                if (glyph != null && !glyph.visible()) {
                    this.run.append(part.font(), text.substring(slice, i), part.color(), part.decorations());
                    slice = next;
                    this.gap += advance;
                } else {
                    BedrockTextFont face = BedrockTextFont.of(glyph == null ? code : glyph.character(code));
                    boolean separate = offset != this.baseline || (this.splitFonts && this.current.breaksBefore(face));
                    if (separate || this.gap != 0) {
                        this.run.append(part.font(), text.substring(slice, i), part.color(), part.decorations());
                        slice = i;
                        if (separate || !this.canPad(face)) {
                            this.flush();
                            this.baseline = offset;
                        } else {
                            this.pad();
                        }
                    }
                    this.current = this.current.include(face);
                    float glyphWidth = glyph != null && glyph.renderedAdvance() >= 0 ? glyph.renderedAdvance() + (bold ? 1 : 0) : advance;
                    this.rendered += glyphWidth;
                    this.gap = advance - glyphWidth;
                }
                i = next;
            }
            this.run.append(part.font(), text.substring(slice, to), part.color(), part.decorations());
        }

        private boolean canPad(BedrockTextFont next) {
            // 私用区间距只能表示至少 2 个整像素，且会让同一段的位图文字切换到细字体。
            return this.gap >= 2 && this.gap == (int) this.gap &&
                    (!this.splitFonts || (this.current != BedrockTextFont.BITMAP && next != BedrockTextFont.BITMAP));
        }

        private void pad() {
            StringBuilder text = new StringBuilder();
            ContainerTitleLayout.appendSpacers(text, (int) this.gap);
            this.run.append(GeyserGlyphSerializer.RESOLVED_FONT, text.toString(), 0xffffff, 0);
            this.rendered += this.gap;
            this.current = BedrockTextFont.UNICODE;
        }

        private void flush() {
            if (this.pieces == null) {
                this.pieces = new ArrayList<>();
            }
            // Java 游标决定下段起点，基岩字宽决定本段 DebugText 的中心。
            if (this.current == BedrockTextFont.UNSET) {
                this.run.finish().clear();
            } else {
                this.pieces.add(new Piece(this.serializeRun(), this.left + this.rendered * 0.5f, this.baseline, this.current));
            }
            this.left += this.rendered + this.gap;
            this.rendered = 0;
            this.current = BedrockTextFont.UNSET;
        }

        private String serializeRun() {
            List<GuiTitlePart> contents = this.run.finish();
            String text = GeyserTextParts.serializeParts(contents, this.locale);
            contents.clear();
            return text;
        }
    }

    static DisplayTextLayout wrapLegacy(String text, int maxWidth, FontData.Font font, boolean splitFonts) {
        if (text.indexOf('§') < 0) {
            return splitPlain(text, maxWidth, font, false, splitFonts);
        }
        StringBuilder visible = new StringBuilder(text.length());
        float[] advances = new float[text.length()];
        List<FormatChange> changes = new ArrayList<>();
        char color = 0;
        boolean formatChanged = false;
        boolean bold = false;
        boolean italic = false;
        boolean obfuscated = false;
        for (int index = 0; index < text.length();) {
            int rawIndex = index;
            int character = text.codePointAt(index);
            index += Character.charCount(character);
            if (character == '§') {
                formatChanged = true;
                if (index == text.length()) {
                    break;
                }
                char code = Character.toLowerCase(text.charAt(index++));
                switch (code) {
                    case 'k' -> obfuscated = true;
                    case 'l' -> bold = true;
                    case 'o' -> italic = true;
                    default -> {
                        color = code == 'r' ? 0 : code;
                        if (code == 'r' || "0123456789abcdef".indexOf(code) >= 0) {
                            bold = false;
                            italic = false;
                            obfuscated = false;
                        }
                    }
                }
                continue;
            }
            int offset = visible.length();
            if (formatChanged) {
                changes.add(new FormatChange(
                        offset,
                        rawIndex - offset,
                        color,
                        bold,
                        italic,
                        obfuscated
                ));
                formatChanged = false;
            }
            advances[offset] = font.advance(character, bold);
            visible.appendCodePoint(character);
        }
        int visibleLength = visible.length();
        TextSlice contents = new TextSlice() {
            private int nextChange;
            private FormatChange active;

            @Override
            public String get(int start, int end) {
                int rawStart = this.rawOffset(start);
                FormatChange prefix = this.active;
                int rawEnd = this.rawOffset(end);
                if (prefix == null || rawStart == rawEnd) {
                    return text.substring(rawStart, rawEnd);
                }
                return prefix.apply(text, rawStart, rawEnd);
            }

            private int rawOffset(int visibleOffset) {
                // 紧邻断点的格式码属于下一行；末尾格式码随原始字符串保留。
                while (this.nextChange < changes.size() && changes.get(this.nextChange).visibleIndex() < visibleOffset) {
                    this.active = changes.get(this.nextChange++);
                }
                return visibleOffset == visibleLength ? text.length() : visibleOffset + (this.active == null ? 0 : this.active.skipped());
            }
        };
        return splitNative(
                visible.toString(),
                (index, codepoint) -> advances[index],
                maxWidth,
                formatChanged,
                splitFonts,
                contents
        );
    }

    private record FormatChange(
            int visibleIndex,
            int skipped,
            char color,
            boolean bold,
            boolean italic,
            boolean obfuscated
    ) {
        String apply(String text, int start, int end) {
            if ((this.color == 0 && !this.bold && !this.italic && !this.obfuscated) || text.startsWith("§r", start)) {
                return text.substring(start, end);
            }
            StringBuilder result = new StringBuilder(end - start + 8);
            if (this.color != 0) {
                result.append('§').append(this.color);
            }
            if (this.obfuscated) {
                result.append("§k");
            }
            if (this.bold) {
                result.append("§l");
            }
            if (this.italic) {
                result.append("§o");
            }
            return result.append(text, start, end).toString();
        }
    }

    record Piece(String text, String shadow, float center, int verticalOffset, float shadowOffset) {
        Piece(String text, float center, int verticalOffset, BedrockTextFont font) {
            this(text, GeyserTextDisplayEntity.withoutTextColors(text), center, verticalOffset, font.shadowOffset());
        }
    }

    record Line(String text, int width, boolean visible, List<Piece> pieces, float shadowOffset) {
        Line(String text, float width, BedrockTextFont font) {
            this(text, (int) Math.ceil(width), hasVisibleText(text), List.of(), font.shadowOffset());
        }

        Line(List<Piece> pieces, float width) {
            this("", (int) Math.ceil(width), !pieces.isEmpty(), pieces, 0);
        }

        private static boolean hasVisibleText(String text) {
            for (int index = 0; index < text.length();) {
                int character = text.codePointAt(index);
                index += Character.charCount(character);
                if (character == '§' && index < text.length()) {
                    index++;
                } else if (!Character.isWhitespace(character)) {
                    return true;
                }
            }
            return false;
        }
    }
}
