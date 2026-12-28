package net.momirealms.craftengine.bedrock.geyser.glyph;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.IntSet;
import net.momirealms.craftengine.bedrock.GuiTitlePart;
import net.momirealms.craftengine.bedrock.geyser.text.GeyserTextParts;
import net.momirealms.craftengine.bedrock.text.ContainerTitleLayout;
import net.momirealms.craftengine.bedrock.text.FontData;
import net.momirealms.craftengine.bedrock.text.FontGlyph;
import net.momirealms.craftengine.bedrock.text.InlineIcon;

import java.util.ArrayList;
import java.util.List;

public final class GeyserInlineImages {
    private static final int BASELINE = 7;
    // 限制整段消息展开的间距字符总数，不随图片槽位数增加。
    static final int MAX_SPACERS = 2432;
    private final GeyserGlyphData glyphs;
    private final String locale;
    private final List<GuiTitlePart> parts = new ArrayList<>();
    private final List<InlineIcon> icons = new ArrayList<>(4);
    private final int limit;
    private final int lineHeight;
    private final boolean chat;
    private StringBuilder lineBuffer;
    private boolean unicode;
    private int spacersLeft = MAX_SPACERS;
    private boolean overflow;

    public GeyserInlineImages(GeyserGlyphData glyphs, String locale, int limit, int lineHeight, boolean chat) {
        this.glyphs = glyphs;
        this.locale = locale;
        this.limit = limit;
        this.lineHeight = lineHeight;
        this.chat = chat;
    }

    public List<InlineIcon> icons() {
        return this.icons;
    }

    public List<GuiTitlePart> parts() {
        return this.parts;
    }

    public boolean overflow() {
        return this.overflow;
    }

    boolean unicode() {
        return this.unicode;
    }

    public boolean collect(Object component) {
        return this.collect(component, 0xffffff, 0);
    }

    public boolean collect(Object component, int color, int decorations) {
        this.parts.clear();
        if (!GeyserTextParts.collectParts(
                component,
                "minecraft:default",
                color,
                decorations,
                this.parts,
                this.locale
        )) {
            return false;
        }
        // 聊天已在序列化时按字体命中过图片或间距字形。
        if (this.chat) {
            return true;
        }
        for (GuiTitlePart part : this.parts) {
            Int2ObjectMap<String> images = this.glyphs.images(part.font());
            FontData.Font font = this.glyphs.font(part.font());
            String text = part.text();
            for (int i = 0; i < text.length();) {
                int code = text.codePointAt(i);
                // 粗体可能把 -1 的进位抵消到零，提示框仍要移除原始间距字符。
                if ((images != null && images.containsKey(code)) || font.advance(code, false) < 0) {
                    return true;
                }
                i += Character.charCount(code);
            }
        }
        return false;
    }

    public boolean matches(String line, boolean name) {
        int position = 0;
        // 不同版本的 Geyser 可能保留原字符，也可能已经将其转换为图集码点。
        for (GuiTitlePart part : this.parts) {
            FontData.Font font = this.glyphs.font(part.font());
            String text = part.text();
            for (int i = 0; i < text.length();) {
                int code = text.codePointAt(i);
                i += Character.charCount(code);
                // 含中日韩字符的聊天行整体使用 Unicode 字宽，包括前面的拉丁字符。
                if (this.chat && !this.unicode && code > 0x7f && code != 0xa0 && (code < 0xe000 || code > 0xf8ff) && font.hudUnicode(code)) {
                    this.unicode = true;
                }
                position = skipFormatting(line, position);
                int actual = position < line.length() ? line.codePointAt(position) : -1;
                if (code != actual) {
                    FontGlyph glyph = font.glyph(code);
                    if (glyph != null && !glyph.visible() && font.advance(code, false) < 0) {
                        continue;
                    }
                    if (glyph == null || !glyph.visible() || glyph.character(code) != actual) {
                        return false;
                    }
                }
                position += Character.charCount(actual);
            }
        }
        position = skipFormatting(line, position);
        return position == line.length() || (name && line.charAt(position) == '\n');
    }

    public String replace(String line, int top) {
        int limit = this.limit;
        int initialIcons = this.icons.size();
        if (this.lineBuffer == null) {
            this.lineBuffer = new StringBuilder(line.length());
        }
        StringBuilder output = this.lineBuffer;
        output.setLength(0);
        int position = 0;
        // 原生标签只能前进。已写入正文的光标单独累计，只有未写出的间距与图片进位可以相互抵消。
        double cursor = 0;
        double gap = 0;
        boolean bold = false;
        for (GuiTitlePart part : this.parts) {
            FontData.Font font = this.glyphs.font(part.font());
            Int2ObjectMap<String> images = this.chat && this.limit == 0 ? null : this.glyphs.images(part.font());
            IntSet spaces = this.chat ? this.glyphs.chatSpaces(part.font()) : null;
            String text = part.text();
            bold = (part.decorations() & 2) != 0;
            for (int i = 0; i < text.length();) {
                int code = text.codePointAt(i);
                i += Character.charCount(code);
                int start = skipFormatting(line, position);
                output.append(line, position, start);
                position = start;
                int actual = position < line.length() ? line.codePointAt(position) : -1;
                FontGlyph glyph = font.glyph(code);
                float advance = font.advance(code, bold);
                if (glyph != null && !glyph.visible()) {
                    if (!this.chat || font.advance(code, false) < 0 || (spaces != null && spaces.contains(code))) {
                        if (actual == code) {
                            position += Character.charCount(code);
                        }
                        gap += advance;
                        continue;
                    }
                    // 保留零宽非连接符等有文本语义的不可见字符。
                    glyph = FontGlyph.IDENTITY_FALLBACK;
                }
                position += Character.charCount(actual);
                String descriptor = images == null ? null : images.get(code);
                if (descriptor != null) {
                    InlineIcon.Image image = this.glyphs.inlineImage(descriptor);
                    double x = cursor + gap;
                    long left = Math.round(x);
                    // 完全移出左边界的图片只累计进位，回退为图集字形会把后续内容向右推。
                    boolean clipped = this.chat && left < 0 && left + image.width() <= 0;
                    boolean draw = !clipped && this.icons.size() < limit && left >= -InlineIcon.OFFSET_BIAS && left < InlineIcon.OFFSET_BIAS
                            && (!this.chat || x + advance <= GeyserChatImages.MAX_IMAGE_RIGHT);
                    if (draw) {
                        this.icons.add(new InlineIcon((int) left, top + BASELINE - image.ascent(), image));
                    }
                    if (draw || clipped || glyph == null || !glyph.usesAtlas(code)) {
                        gap += advance;
                        continue;
                    }
                }
                cursor += this.appendGap(output, gap, bold);
                gap = 0;
                output.appendCodePoint(glyph == null ? actual : glyph.character(code));
                if (code != '\n') {
                    cursor += this.unicode && (glyph == null || !glyph.usesAtlas(code))
                            ? GeyserChatImages.unicodeAdvance(code, bold, advance)
                            : advance;
                }
                if (this.chat && cursor > GeyserChatImages.MAX_IMAGE_RIGHT) {
                    limit = 0;
                }
                if (code == '\n') {
                    cursor = 0;
                    top += this.lineHeight;
                }
            }
        }
        this.appendGap(output, gap, bold);
        // 药水效果等附加说明不属于名称组件，保留 Geyser 原样追加的格式码和换行。
        output.append(line, position, line.length());
        return this.icons.size() == initialIcons && line.contentEquals(output) ? line : output.toString();
    }

    static int skipFormatting(String line, int start) {
        while (start + 1 < line.length() && line.charAt(start) == '§') {
            start += 2;
        }
        return start;
    }

    private int appendGap(StringBuilder output, double gap, boolean bold) {
        int width = Math.round((float) gap);
        if (width <= 0) {
            return 0;
        }
        // 在展开前限制整段内容的间距字符数量，避免异常 space 字宽生成巨大的字符串。
        int count = Math.ceilDiv(width, ContainerTitleLayout.MAX_SPACER + (bold ? 1 : 0));
        if (count > this.spacersLeft) {
            this.overflow = true;
            return 0;
        }
        this.spacersLeft -= count;
        if (!bold) {
            width = Math.max(2, width);
            ContainerTitleLayout.appendSpacers(output, width);
            return width;
        }
        width = Math.max(3, width);
        for (int remaining = width; remaining > 0;) {
            int step = Math.min(remaining, ContainerTitleLayout.MAX_SPACER + 1);
            if (remaining > step && remaining - step < 3) {
                step = remaining - 3;
            }
            output.appendCodePoint(ContainerTitleLayout.SPACER_FIRST + step - 3);
            remaining -= step;
        }
        return width;
    }
}
