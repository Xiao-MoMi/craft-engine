package net.momirealms.craftengine.bedrock.geyser.item;

import net.momirealms.craftengine.bedrock.GuiTitlePart;
import net.momirealms.craftengine.bedrock.geyser.glyph.GeyserGlyphData;
import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayer;
import net.momirealms.craftengine.bedrock.geyser.util.GeyserTextParts;
import net.momirealms.craftengine.bedrock.text.BedrockTooltip;
import net.momirealms.craftengine.bedrock.text.ContainerTitleLayout;
import net.momirealms.craftengine.bedrock.text.FontData;
import net.momirealms.craftengine.bedrock.text.FontGlyph;
import net.momirealms.craftengine.bedrock.text.GuiGlyphImage;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.nbt.NbtMapBuilder;
import org.cloudburstmc.nbt.NbtType;
import org.geysermc.geyser.inventory.GeyserItemStack;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponentTypes;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.TooltipDisplay;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

final class GeyserTooltipImages {
    private static final int LINE_HEIGHT = 10;
    private static final int BASELINE = 7;
    private static final int MAX_SPACERS = BedrockTooltip.MAX_IMAGES * Math.ceilDiv(2 * BedrockTooltip.OFFSET_BIAS, ContainerTitleLayout.MAX_SPACER);
    private final GeyserGlyphData glyphs;
    private final String locale;
    private final List<GuiTitlePart> parts = new ArrayList<>();
    private final List<BedrockTooltip.Icon> icons = new ArrayList<>(BedrockTooltip.MAX_IMAGES);
    private final int limit;
    private int spacersLeft = MAX_SPACERS;
    private boolean overflow;

    GeyserTooltipImages(GeyserGlyphData glyphs, String locale, boolean showImages) {
        this.glyphs = glyphs;
        this.locale = locale;
        this.limit = showImages ? BedrockTooltip.MAX_IMAGES : 0;
    }

    @Nullable
    static NbtMap render(NbtMap tag, GeyserItemStack stack, String name, String prefix, GeyserPlayer player) {
        GeyserGlyphData glyphs = player.glyphs();
        NbtMap display = tag.getCompound("display");
        List<String> lore = display.getList("Lore", NbtType.STRING);
        if (!glyphs.mayContainImage(name)) {
            int i = 0;
            while (i < lore.size() && !glyphs.mayContainImage(lore.get(i))) {
                i++;
            }
            if (i == lore.size()) {
                return null;
            }
        }
        GeyserTooltipImages images = new GeyserTooltipImages(glyphs, player.session().locale(), true);
        return images.render(tag, stack, name, prefix, lore);
    }

    @Nullable
    private NbtMap render(NbtMap tag, GeyserItemStack stack, String name, String prefix, List<String> lore) {
        NbtMap display = tag.getCompound("display");
        String rendered = display.containsKey("Name") && this.glyphs.mayContainImage(name) ? this.replaceName(stack, name) : name;
        List<String> lines = lore;
        if (!lore.isEmpty()) {
            TooltipDisplay visibility = stack.getComponent(DataComponentTypes.TOOLTIP_DISPLAY);
            if (visibility == null || !visibility.hiddenComponents().contains(DataComponentTypes.LORE)) {
                List<?> source = stack.getComponent(DataComponentTypes.LORE);
                if (source != null && !source.isEmpty() && source.size() <= lore.size()) {
                    int y = height(name) + LINE_HEIGHT * tag.getList("ench", NbtType.COMPOUND).size();
                    lines = this.replaceLore(source, lore, y);
                }
            }
        }
        if (rendered == name && lines == lore) {
            return null;
        }
        String header = prefix;
        if (this.limit > 0) {
            header = this.overflow ? null : BedrockTooltip.withImages(prefix, this.icons);
            if (header == null) {
                return new GeyserTooltipImages(this.glyphs, this.locale, false).render(tag, stack, name, prefix, lore);
            }
        }
        NbtMapBuilder result = display.toBuilder().putString("Name", header + rendered);
        if (lines != lore) {
            result.putList("Lore", NbtType.STRING, lines);
        }
        return result.build();
    }

    String replaceName(GeyserItemStack stack, String name) {
        Object source = stack.getComponent(DataComponentTypes.CUSTOM_NAME);
        if (source == null) {
            source = stack.getComponent(DataComponentTypes.ITEM_NAME);
        }
        return source != null && this.collect(source) && this.matches(name, true) ? this.replace(name, 0) : name;
    }

    private List<String> replaceLore(List<?> source, List<String> lore, int y) {
        List<String> result = lore;
        // Geyser 会在 Lore 前插入 Java 独有的附魔，末尾追加属性和耐久。只替换能与原组件对上的行。
        int extra = lore.size() - source.size();
        int offset = 0;
        int next = 0;
        for (int i = 0; i < lore.size(); i++) {
            String line = lore.get(i);
            if (this.glyphs.mayContainImage(line)) {
                for (int shift = offset; shift <= Math.min(i - next, extra); shift++) {
                    int index = i - shift;
                    if (index < source.size() && this.collect(source.get(index)) && this.matches(line, false)) {
                        String rendered = this.replace(line, y);
                        if (rendered != line) {
                            if (result == lore) {
                                result = new ArrayList<>(lore);
                            }
                            result.set(i, rendered);
                        }
                        offset = shift;
                        next = index + 1;
                        break;
                    }
                }
            }
            y += height(line);
        }
        return result;
    }

    private boolean collect(Object component) {
        this.parts.clear();
        return GeyserTextParts.collectParts(
                component,
                "minecraft:default",
                0xffffff,
                0,
                this.parts,
                this.locale
        ) && this.glyphs.layout().hasMenuImage(this.parts, false);
    }

    private boolean matches(String line, boolean name) {
        int position = 0;
        // 不同版本的 Geyser 可能保留原字符，也可能已经将其转换为图集码点。
        for (GuiTitlePart part : this.parts) {
            FontData.Font font = this.glyphs.font(part.font());
            String text = part.text();
            for (int i = 0; i < text.length();) {
                int code = text.codePointAt(i);
                i += Character.charCount(code);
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

    private String replace(String line, int top) {
        StringBuilder output = new StringBuilder(line.length());
        int position = 0;
        float x = 0;
        float gap = 0;
        boolean bold = false;
        for (GuiTitlePart part : this.parts) {
            FontData.Font font = this.glyphs.font(part.font());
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
                    if (actual == code) {
                        position += Character.charCount(code);
                    }
                    x += advance;
                    gap += advance;
                    continue;
                }
                position += Character.charCount(actual);
                String image = this.glyphs.image(part.font(), code);
                if (image != null) {
                    boolean draw = this.icons.size() < this.limit;
                    if (draw) {
                        int ascent = GuiGlyphImage.ascent(image);
                        this.icons.add(new BedrockTooltip.Icon(Math.round(x), top + BASELINE - ascent, image));
                    }
                    if (draw || glyph == null || !glyph.usesAtlas(code)) {
                        x += advance;
                        gap += advance;
                        continue;
                    }
                }
                gap = this.appendGap(output, gap, bold);
                output.appendCodePoint(glyph == null ? actual : glyph.character(code));
                if (code == '\n') {
                    x = 0;
                    gap = 0;
                    top += LINE_HEIGHT;
                } else {
                    x += advance;
                }
            }
        }
        this.appendGap(output, gap, bold);
        return output.append(line, position, line.length()).toString();
    }

    private static int skipFormatting(String line, int start) {
        while (start + 1 < line.length() && line.charAt(start) == '§') {
            start += 2;
        }
        return start;
    }

    private float appendGap(StringBuilder output, float gap, boolean bold) {
        int width = Math.round(gap);
        if (width <= 0) {
            return gap;
        }
        // 在展开前限制整个物品的间距字符数量，避免异常 space 字宽生成巨大的字符串。
        int count = Math.ceilDiv(width, ContainerTitleLayout.MAX_SPACER + (bold ? 1 : 0));
        if (count > this.spacersLeft) {
            this.overflow = true;
            return 0;
        }
        this.spacersLeft -= count;
        if (!bold) {
            width = Math.max(2, width);
            ContainerTitleLayout.appendSpacers(output, width);
            return gap - width;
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
        return gap - width;
    }

    private static int height(String line) {
        int height = LINE_HEIGHT;
        for (int i = line.indexOf('\n'); i >= 0; i = line.indexOf('\n', i + 1)) {
            height += LINE_HEIGHT;
        }
        return height;
    }
}
