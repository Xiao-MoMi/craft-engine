package net.momirealms.craftengine.bedrock.geyser.glyph;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.momirealms.craftengine.bedrock.GuiTitlePart;
import net.momirealms.craftengine.bedrock.GuiTitlePart.Shadow;
import net.momirealms.craftengine.bedrock.geyser.text.GeyserTextParts;
import net.momirealms.craftengine.bedrock.text.FontData;
import net.momirealms.craftengine.bedrock.text.FontGlyph;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public final class GeyserItemGlyphLine implements GeyserTextParts.PartSink {
    private final GeyserGlyphData glyphs;
    private final String locale;
    private final Part first = new Part();
    private Part last;
    private boolean layout;
    private boolean split;
    private StringBuilder buffer;

    public GeyserItemGlyphLine(GeyserGlyphData glyphs, String locale) {
        this.glyphs = glyphs;
        this.locale = locale;
    }

    @Override
    public boolean needsStyle() {
        return false;
    }

    public boolean collect(Object component) {
        this.last = null;
        this.layout = false;
        this.split = false;
        if (!GeyserTextParts.collectHud(component, this, this.locale) || this.layout) {
            return false;
        }
        if (!this.split) {
            return true;
        }
        // 按 UTF-16 单元切分的插件可能拆开一个码点。仅此时按原样式重新合并相邻文本。
        List<GuiTitlePart> parts = GeyserTextParts.collectTitle(component, this.locale);
        if (parts == null) {
            return false;
        }
        this.last = null;
        for (GuiTitlePart part : parts) {
            this.add(part.font(), part.text());
        }
        return !this.layout;
    }

    @Override
    public void append(String font, String text, int color, int decorations, Shadow shadow) {
        if (this.layout || this.split) {
            return;
        }
        if (this.last != null && Character.isLowSurrogate(text.charAt(0))) {
            this.split = true;
            return;
        }
        this.add(font, text);
    }

    private void add(String font, String text) {
        FontData.Font data = this.glyphs.font(font);
        if (this.glyphs.mayNeedInlineLayout(text)) {
            Int2ObjectMap<String> images = this.glyphs.images(font);
            for (int i = 0; i < text.length();) {
                int code = text.codePointAt(i);
                if (code == '§') {
                    i += 2;
                    continue;
                }
                if ((images != null && images.containsKey(code)) || data.advance(code, false) < 0) {
                    this.layout = true;
                    return;
                }
                i += Character.charCount(code);
            }
        }
        // 同一件物品逐行复用片段，只有遇到更多子组件时才扩容。
        if (this.last == null) {
            this.last = this.first;
        } else {
            if (this.last.next == null) {
                this.last.next = new Part();
            }
            this.last = this.last.next;
        }
        this.last.text = text;
        this.last.font = data;
    }

    public String render(Object component, String line, boolean name) {
        String rendered = this.collect(component) ? this.match(line, name, true) : null;
        return rendered == null ? line : rendered;
    }

    @Nullable
    public String match(String line, boolean name, boolean rewrite) {
        int position = 0;
        int start = 0;
        Part end = this.last == null ? this.first : this.last.next;
        for (Part part = this.first; part != end; part = part.next) {
            String text = part.text;
            for (int i = 0; i < text.length();) {
                int code = text.codePointAt(i);
                if (code == '§') {
                    i += 2;
                    continue;
                }
                i += Character.charCount(code);
                position = GeyserInlineImages.skipFormatting(line, position);
                if (position == line.length()) {
                    return null;
                }
                int actual = line.codePointAt(position);
                if (actual != code) {
                    FontGlyph glyph = part.font.glyph(code);
                    if (glyph == null || glyph.character(code) != actual) {
                        return null;
                    }
                } else if (rewrite) {
                    FontGlyph glyph = part.font.glyph(code);
                    if (glyph != null && GeyserGlyphData.isItemGlyph(part.font, code, glyph)) {
                        if (this.buffer == null) {
                            this.buffer = new StringBuilder(line.length());
                        } else if (start == 0) {
                            this.buffer.setLength(0);
                        }
                        this.buffer.append(line, start, position).appendCodePoint(glyph.character());
                        start = position + Character.charCount(actual);
                    }
                }
                position += Character.charCount(actual);
            }
        }
        position = GeyserInlineImages.skipFormatting(line, position);
        if (position != line.length() && (!name || line.charAt(position) != '\n')) {
            return null;
        }
        return start == 0 ? line : this.buffer.append(line, start, line.length()).toString();
    }

    private static final class Part {
        private FontData.Font font;
        private String text;
        private Part next;
    }
}
