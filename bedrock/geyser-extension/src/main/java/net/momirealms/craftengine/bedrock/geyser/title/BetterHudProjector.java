package net.momirealms.craftengine.bedrock.geyser.title;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.momirealms.craftengine.bedrock.GuiTitlePart;
import net.momirealms.craftengine.bedrock.geyser.CraftEngineGeyserExtension;
import net.momirealms.craftengine.bedrock.geyser.util.GeyserTextParts;
import net.momirealms.craftengine.bedrock.text.BetterHudFrame;
import net.momirealms.craftengine.bedrock.text.BetterHudMapping;
import net.momirealms.craftengine.bedrock.text.BetterHudMapping.Glyph;
import net.momirealms.craftengine.bedrock.text.BetterHudMapping.Group;
import net.momirealms.craftengine.bedrock.text.BetterHudMapping.Kind;
import net.momirealms.craftengine.bedrock.text.ContainerTitleCodec;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

final class BetterHudProjector implements GeyserTextParts.PartSink {
    private final BetterHudMapping mapping;
    private final Object defaultFont;
    private final BetterHudFrame frame;
    private final int[] counts;
    private final int[] indices;
    private final int[] groupBytes;
    private final StringBuilder text = new StringBuilder();
    private final BetterHudHeadRun head = new BetterHudHeadRun();
    private Draw[] draws = new Draw[32];
    private int size;
    private int cursor;
    private int textColor;
    private int textDecorations;
    private int nextX;
    private boolean merged;
    private int available;
    private boolean warned;
    private boolean warnedBudget;
    private boolean started;
    private boolean discarded;
    private boolean translated;

    BetterHudProjector(String prefix, BetterHudMapping mapping, @Nullable Object defaultFont) {
        this.mapping = mapping;
        this.defaultFont = defaultFont;
        this.frame = new BetterHudFrame(prefix, mapping);
        this.counts = new int[mapping.groups().size()];
        this.indices = new int[this.counts.length];
        this.groupBytes = new int[this.counts.length];
    }

    void begin() {
        this.size = 0;
        this.discarded = false;
        this.available = BetterHudFrame.MAX_BYTES - BetterHudFrame.PREFIX_BYTES - this.counts.length * BetterHudMapping.GROUP_BYTES;
        Arrays.fill(this.counts, 0);
        Arrays.fill(this.groupBytes, 0);
    }

    boolean collect(Object component, String locale, @Nullable Cache cache) {
        // 淘汰组会改变后续文字的拼接方式。只有整条能原样放入、且本帧尚未淘汰任何组时才复用。
        if (cache != null && !this.discarded && cache.fits(this.size, this.available)) {
            for (int i = 0; i < cache.size; i++) {
                Draw draw = cache.draws[i];
                this.allocate(draw.glyph, draw.bytes).copyFrom(draw);
            }
            return cache.merged;
        }
        int first = this.size;
        int before = this.available;
        // 各 BossBar 从独立原点开始，不能跨条拼接文字或头像。槽位和字节预算由整帧共享。
        this.cursor = 0;
        this.merged = false;
        this.translated = false;
        this.started = false;
        this.head.reset();
        this.text.setLength(0);
        if (!GeyserTextParts.collectHud(component, this, locale)) {
            if (!this.warned) {
                this.warned = true;
                CraftEngineGeyserExtension.instance().logger().warning("Unsupported BetterHud component for " + this.mapping.spaceFont());
            }
            this.merged = true;
        }
        this.flushText();
        if (cache != null && cache.size == 0 && !this.discarded && !this.translated) {
            int bytes = before - this.available;
            if (bytes <= Cache.MAX_BYTES) {
                cache.save(this.draws, first, this.size, bytes, this.merged);
            }
        }
        return this.merged;
    }

    @Override
    public void translated() {
        // Geyser 可能异步加载语言文件，组件本身不变也要重新翻译。
        this.translated = true;
    }

    String finish(String previous) {
        this.frame.beginGroups(this.counts, this.indices);
        for (int i = 0; i < this.size; i++) {
            Draw draw = this.draws[i];
            Glyph glyph = draw.glyph;
            int index = this.indices[glyph.group()]++;
            if (this.mapping.groups().get(glyph.group()).kind() != Kind.TEXT) {
                this.frame.image(
                        index,
                        draw.x,
                        glyph.y(),
                        glyph.width(),
                        glyph.height(),
                        glyph.texture() < 0 ? 0 : this.mapping.texture(glyph.texture(), draw.color)
                );
            } else {
                this.frame.text(index, draw.x, glyph.y(), draw.text, draw.bytes);
                draw.text = null;
            }
        }
        return this.frame.matches(previous) ? previous : this.frame.encode();
    }

    private void discardLargest(int[] usage) {
        this.discarded = true;
        // 超额时只移除占用相应预算最多的组，原地压紧槽位供后续 Popup 复用。
        int group = 0;
        for (int i = 1; i < usage.length; i++) {
            if (usage[i] > usage[group]) {
                group = i;
            }
        }
        if (!this.warnedBudget) {
            this.warnedBudget = true;
            CraftEngineGeyserExtension.instance().logger().warning("BetterHud frame budget exceeded. Skipping draw group " + group);
        }
        this.available += this.groupBytes[group];
        this.groupBytes[group] = -1;
        this.counts[group] = 0;
        int kept = 0;
        for (int i = 0; i < this.size; i++) {
            Draw draw = this.draws[i];
            if (draw.glyph.group() == group) {
                draw.text = null;
                continue;
            }
            this.draws[i] = this.draws[kept];
            this.draws[kept++] = draw;
        }
        this.size = kept;
    }

    @Override
    public boolean skip(Object font) {
        if (font.equals(this.defaultFont)) {
            this.head.reset();
            this.merged = true;
            return true;
        }
        return false;
    }

    @Override
    public void append(String font, String content, int color, int decorations, GuiTitlePart.Shadow shadow) {
        Int2ObjectMap<Glyph> glyphs = this.mapping.font(font);
        if (glyphs == null) {
            this.missing(font, -1);
            return;
        }
        for (int i = 0; i < content.length();) {
            int code = content.codePointAt(i);
            i += Character.charCount(code);
            Glyph glyph = glyphs.get(code);
            boolean missing = glyph == null;
            if (missing && Character.getType(code) != Character.PRIVATE_USE && !Character.isISOControl(code)) {
                // BetterHud 未收录的普通字符仍输出原文，宽度表的默认值为 0，另有 1px 字间距。
                glyph = glyphs.get(' ');
            }
            if (glyph == null || (missing && (glyph.group() < 0 || glyph.texture() >= 0))) {
                this.missing(font, code);
                continue;
            }
            // BetterHud 在整条标题前插入一次 -1，随后每个子布局依靠自身的空格字形回到原点。
            if (!this.started) {
                this.started = true;
                if (code == 0xCFFFF && font.equals(this.mapping.spaceFont())) {
                    continue;
                }
            }
            int advance = (missing ? 1 : glyph.advance()) + ((decorations & 2) != 0 ? 1 : 0);
            Group group = glyph.group() < 0 ? null : this.mapping.groups().get(glyph.group());
            boolean pixel = group != null && group.kind() == Kind.HEAD;
            if (pixel || this.head.active()) {
                if (this.head.accept(glyphs, glyph, group, this.cursor)) {
                    Glyph first = this.head.first();
                    if (this.groupBytes[first.group()] >= 0) {
                        this.flushText();
                        this.place(first, this.head.x(), 0);
                    }
                }
            }
            if (group != null && !pixel && this.groupBytes[glyph.group()] >= 0) {
                int x = (int) Math.round((this.cursor + glyph.x() - group.pivotX()) * group.scaleX() + group.pivotX());
                if (group.kind() == Kind.IMAGE) {
                    this.flushText();
                    this.place(glyph, x, color);
                } else {
                    this.letter(
                            glyph,
                            x,
                            code,
                            color,
                            decorations,
                            advance
                    );
                }
            }
            this.cursor += advance;
        }
    }

    private void missing(String font, int code) {
        this.head.reset();
        // 无法推断宽度时断开当前文本，后续组件从最后已知的位置继续。
        this.flushText();
        if (!this.warned) {
            this.warned = true;
            String missing = code < 0 ? "font " + font : "glyph U+" + Integer.toHexString(code) + " in " + font;
            CraftEngineGeyserExtension.instance().logger().warning("Missing BetterHud " + missing + ". Skipping it without advancing. Check the loaded .cedata.");
        }
    }

    private boolean place(Glyph glyph, int x, int color) {
        if (!BetterHudFrame.validImageSize(glyph.width(), glyph.height()) && this.mapping.groups().get(glyph.group()).kind() != Kind.TEXT) {
            return false;
        }
        if (this.size == BetterHudFrame.MAX_DYNAMIC_SLOTS) {
            this.discardLargest(this.counts);
        } else if (this.available < BetterHudFrame.SLOT_BYTES) {
            this.discardLargest(this.groupBytes);
        }
        if (this.groupBytes[glyph.group()] < 0) {
            return false;
        }
        Draw draw = this.allocate(glyph, 0);
        draw.x = x;
        draw.color = color;
        return true;
    }

    private Draw allocate(Glyph glyph, int textBytes) {
        if (this.size == this.draws.length) {
            this.draws = Arrays.copyOf(this.draws, this.size * 2);
        }
        Draw draw = this.draws[this.size];
        if (draw == null) {
            this.draws[this.size] = draw = new Draw();
        }
        draw.glyph = glyph;
        draw.bytes = textBytes;
        this.size++;
        this.counts[glyph.group()]++;
        this.groupBytes[glyph.group()] += BetterHudFrame.SLOT_BYTES + textBytes;
        this.available -= BetterHudFrame.SLOT_BYTES + textBytes;
        return draw;
    }

    private void letter(
            Glyph glyph,
            int x,
            int code,
            int color,
            int decorations,
            int advance
    ) {
        if (!this.text.isEmpty()) {
            Glyph previous = this.draws[this.size - 1].glyph;
            if (glyph.group() != previous.group() || glyph.y() != previous.y() || this.cursor != this.nextX) {
                this.flushText();
            }
        }
        if (this.text.isEmpty()) {
            if (!this.place(glyph, x, color)) {
                return;
            }
            this.textColor = 0xffffff;
            this.textDecorations = 0;
        }
        if (this.textColor != color || this.textDecorations != decorations) {
            if (this.textDecorations != 0) {
                this.text.append("§r");
            }
            this.text.append('§').append(GuiTitlePart.Builder.nearestLegacyColor(color));
            if ((decorations & 1) != 0) {
                this.text.append("§k");
            }
            if ((decorations & 2) != 0) {
                this.text.append("§l");
            }
            if ((decorations & 16) != 0) {
                this.text.append("§o");
            }
            this.textColor = color;
            this.textDecorations = decorations;
        }
        this.text.appendCodePoint(code);
        this.nextX = this.cursor + advance;
        if (this.text.length() > BetterHudFrame.MAX_BYTES) {
            this.flushText();
        }
    }

    private void flushText() {
        if (!this.text.isEmpty()) {
            Draw draw = this.draws[this.size - 1];
            int group = draw.glyph.group();
            int bytes = ContainerTitleCodec.utf8Length(this.text, 0);
            this.groupBytes[group] += bytes;
            this.available -= bytes;
            if (this.available < 0) {
                this.discardLargest(this.groupBytes);
            }
            if (this.groupBytes[group] >= 0) {
                draw.text = this.text.toString();
                draw.bytes = bytes;
            }
            this.text.setLength(0);
        }
    }

    static final class Cache {
        // 按七条均分一帧的字节预算，只限制缓存大小，不影响大布局的正常绘制。
        private static final int MAX_BYTES = BetterHudFrame.MAX_BYTES / BetterHudSession.MAX_SOURCES;
        private Draw[] draws = new Draw[0];
        private int size;
        private int bytes;
        private boolean merged;

        private boolean fits(int used, int available) {
            return this.size > 0 && used + this.size <= BetterHudFrame.MAX_DYNAMIC_SLOTS && this.bytes <= available;
        }

        void clear() {
            for (int i = 0; i < this.size; i++) {
                this.draws[i].text = null;
            }
            this.size = 0;
        }

        private void save(Draw[] source, int first, int end, int bytes, boolean merged) {
            this.size = end - first;
            this.bytes = bytes;
            this.merged = merged;
            if (this.draws.length < this.size) {
                int previous = this.draws.length;
                this.draws = Arrays.copyOf(this.draws, this.size);
                for (int i = previous; i < this.size; i++) {
                    this.draws[i] = new Draw();
                }
            }
            for (int i = 0; i < this.size; i++) {
                this.draws[i].copyFrom(source[first + i]);
            }
        }
    }

    private static final class Draw {
        private Glyph glyph;
        private int x;
        private int color;
        private String text;
        private int bytes;

        private void copyFrom(Draw source) {
            this.glyph = source.glyph;
            this.x = source.x;
            this.color = source.color;
            this.text = source.text;
            this.bytes = source.bytes;
        }
    }
}
