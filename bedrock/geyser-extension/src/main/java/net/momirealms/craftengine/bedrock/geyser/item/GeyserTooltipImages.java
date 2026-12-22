package net.momirealms.craftengine.bedrock.geyser.item;

import net.momirealms.craftengine.bedrock.geyser.glyph.GeyserGlyphData;
import net.momirealms.craftengine.bedrock.geyser.glyph.GeyserInlineImages;
import net.momirealms.craftengine.bedrock.geyser.glyph.GeyserItemGlyphLine;
import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayer;
import net.momirealms.craftengine.bedrock.geyser.proxy.text.AdventureComponentProxy;
import net.momirealms.craftengine.bedrock.geyser.proxy.text.AdventureTextComponentProxy;
import net.momirealms.craftengine.bedrock.text.BedrockTooltip;
import net.momirealms.craftengine.bedrock.text.InlineIcon;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.nbt.NbtMapBuilder;
import org.cloudburstmc.nbt.NbtType;
import org.cloudburstmc.protocol.bedrock.data.inventory.ItemData;
import org.geysermc.geyser.inventory.GeyserItemStack;
import org.geysermc.geyser.item.components.Rarity;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponentTypes;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.ItemEnchantments;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.TooltipDisplay;
import org.jetbrains.annotations.Nullable;

import java.util.List;

final class GeyserTooltipImages {
    private static final int LINE_HEIGHT = 10;
    private final GeyserGlyphData glyphs;
    private final String locale;
    private final GeyserInlineImages images;
    private final boolean showImages;
    private int contentHeight;
    private BedrockTooltip.NameLayout nameLayout;

    GeyserTooltipImages(GeyserGlyphData glyphs, String locale, boolean showImages) {
        this.glyphs = glyphs;
        this.locale = locale;
        this.showImages = showImages;
        this.images = new GeyserInlineImages(glyphs, locale, showImages ? InlineIcon.MAX_IMAGES : 0, LINE_HEIGHT, false);
    }

    static boolean mayNeedGlyphs(ItemData item, GeyserGlyphData glyphs) {
        return containsGlyphs(item, glyphs, true);
    }

    static boolean mayNeedGlyphSource(ItemData item, GeyserGlyphData glyphs) {
        return containsGlyphs(item, glyphs, false);
    }

    private static boolean containsGlyphs(ItemData item, GeyserGlyphData glyphs, boolean includeTargets) {
        NbtMap tag = item.getTag();
        if (tag == null || !glyphs.hasItemGlyphs()) {
            return false;
        }
        NbtMap display = tag.getCompound("display");
        if (display == NbtMap.EMPTY) {
            return false;
        }
        if (glyphs.mayNeedItemGlyphs(display.getString("Name"), includeTargets)) {
            return true;
        }
        List<String> lines = display.getList("Lore", NbtType.STRING);
        for (int i = 0; i < lines.size(); i++) {
            if (glyphs.mayNeedItemGlyphs(lines.get(i), includeTargets)) {
                return true;
            }
        }
        return false;
    }

    static ItemData applyGlyphs(ItemData item, GeyserItemStack stack, GeyserGlyphData glyphs, String locale) {
        NbtMap tag = item.getTag();
        if (tag == null || !glyphs.hasItemGlyphs()) {
            return item;
        }
        TooltipDisplay visibility = stack.getComponent(DataComponentTypes.TOOLTIP_DISPLAY);
        if (visibility != null && visibility.hideTooltip()) {
            return item;
        }
        NbtMap display = tag.getCompound("display");
        String name = display.getString("Name");
        GeyserItemGlyphLine matcher = null;
        String rendered = name;
        if (glyphs.mayNeedItemGlyphs(name)) {
            Object source = stack.getComponent(DataComponentTypes.CUSTOM_NAME);
            if (source == null) {
                source = stack.getComponent(DataComponentTypes.ITEM_NAME);
            }
            if (source != null && mayMapName(source, glyphs)) {
                matcher = new GeyserItemGlyphLine(glyphs, locale);
                rendered = matcher.render(source, name, true);
            }
        }
        String[] lines = null;
        List<String> lore = display.getList("Lore", NbtType.STRING);
        if (!lore.isEmpty() && (visibility == null || !visibility.hiddenComponents().contains(DataComponentTypes.LORE))) {
            List<?> source = stack.getComponent(DataComponentTypes.LORE);
            if (source != null && !source.isEmpty() && source.size() <= lore.size()) {
                if (matcher == null) {
                    matcher = new GeyserItemGlyphLine(glyphs, locale);
                }
                lines = glyphLore(matcher, glyphs, source, lore);
            }
        }
        if (rendered == name && lines == null) {
            return item;
        }
        NbtMapBuilder result = display.toBuilder();
        if (rendered != name) {
            result.putString("Name", rendered);
        }
        if (lines != null) {
            result.putList("Lore", NbtType.STRING, lines);
        }
        return item.toBuilder().tag(tag.toBuilder().putCompound("display", result.build()).build()).build();
    }

    private static boolean mayMapName(Object component, GeyserGlyphData glyphs) {
        AdventureComponentProxy proxy = AdventureComponentProxy.INSTANCE;
        return !AdventureTextComponentProxy.CLASS.isInstance(component) || proxy.font(component) != null
                || !proxy.children(component).isEmpty() || glyphs.hasDefaultReplacement(AdventureTextComponentProxy.INSTANCE.content(component));
    }

    @Nullable
    private static String[] glyphLore(GeyserItemGlyphLine matcher, GeyserGlyphData glyphs, List<?> source, List<String> lore) {
        int extra = lore.size() - source.size();
        int offset = 0;
        if (extra > 0) {
            int first = 0;
            while (first < lore.size() && !glyphs.mayNeedItemGlyphs(lore.get(first))) {
                first++;
            }
            if (first == lore.size()) {
                return null;
            }
            offset = loreOffset(matcher, source, lore, extra);
            if (offset < 0) {
                return null;
            }
        }
        String[] result = null;
        for (int i = 0; i < source.size(); i++) {
            int index = i + offset;
            String line = lore.get(index);
            boolean rewrite = glyphs.mayNeedItemGlyphs(line);
            if ((!rewrite && extra == 0) || !matcher.collect(source.get(i))) {
                continue;
            }
            String rendered = matcher.match(line, false, rewrite);
            if (rendered == null) {
                if (extra > 0) {
                    return null;
                }
                continue;
            }
            if (rendered != line) {
                if (result == null) {
                    result = lore.toArray(new String[lore.size()]);
                }
                result[index] = rendered;
            }
        }
        return result;
    }

    private static int loreOffset(GeyserItemGlyphLine matcher, List<?> source, List<String> lore, int extra) {
        // 附魔在前，属性和耐久在后。确定唯一偏移后，剩余行在改写时继续校验，任一行不匹配都保留原 Lore。
        int[] candidates = null;
        int count = extra + 1;
        for (int i = 0; i < source.size(); i++) {
            if (!matcher.collect(source.get(i))) {
                continue;
            }
            int[] previous = candidates;
            int first = -1;
            int matches = 0;
            for (int j = 0; j < count; j++) {
                int shift = previous == null ? j : previous[j];
                if (matcher.match(lore.get(i + shift), false, false) == null) {
                    continue;
                }
                if (matches == 0) {
                    first = shift;
                } else {
                    if (candidates == null) {
                        candidates = new int[count];
                    }
                    candidates[matches] = shift;
                }
                matches++;
            }
            if (matches <= 1) {
                return first;
            }
            candidates[0] = first;
            count = matches;
        }
        return -1;
    }

    @Nullable
    static NbtMap render(NbtMap tag, GeyserItemStack stack, String name, String prefix, GeyserPlayer player) {
        GeyserGlyphData glyphs = player.glyphs();
        NbtMap display = tag.getCompound("display");
        List<String> lore = display.getList("Lore", NbtType.STRING);
        if (!glyphs.mayNeedInlineLayout(name)) {
            int i = 0;
            while (i < lore.size() && !glyphs.mayNeedInlineLayout(lore.get(i))) {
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
        String rendered = display.containsKey("Name") ? this.replaceName(stack, name) : name;
        int nameCount = this.images.icons().size();
        String[] lines = null;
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
        if (rendered == name && lines == null) {
            return null;
        }
        String header = prefix;
        if (this.showImages) {
            boolean alignLore = lines != null && nameCount < this.images.icons().size() && this.contentHeight < 10000;
            header = this.images.overflow() ? null : BedrockTooltip.withImages(prefix, this.images.icons(), nameCount, alignLore ? this.contentHeight : 0, this.nameLayout);
            if (header == null) {
                return new GeyserTooltipImages(this.glyphs, this.locale, false).render(tag, stack, name, prefix, lore);
            }
            if (alignLore) {
                // 客户端可能在 Lore 前后插入描述行，只有尾标记仍在末尾时才能按底边定位。
                lines[lines.length - 1] += BedrockTooltip.LORE_END;
            }
        }
        NbtMapBuilder result = display.toBuilder().putString("Name", header + rendered);
        if (lines != null) {
            result.putList("Lore", NbtType.STRING, lines);
        }
        return result.build();
    }

    private static int nameColor(GeyserItemStack stack) {
        Integer id = stack.getComponent(DataComponentTypes.RARITY);
        Rarity rarity = id == null ? Rarity.COMMON : Rarity.fromId(id);
        ItemEnchantments enchantments = stack.getComponent(DataComponentTypes.ENCHANTMENTS);
        if (enchantments != null && !enchantments.getEnchantments().isEmpty()) {
            rarity = rarity.raised();
        }
        return switch (rarity) {
            case UNCOMMON -> 0xffff55;
            case RARE -> 0x55ffff;
            case EPIC -> 0xff55ff;
            default -> 0xffffff;
        };
    }

    String replaceName(GeyserItemStack stack, String name) {
        if (!this.glyphs.mayNeedInlineLayout(name)) {
            return name;
        }
        Object custom = stack.getComponent(DataComponentTypes.CUSTOM_NAME);
        Object source = custom != null ? custom : stack.getComponent(DataComponentTypes.ITEM_NAME);
        if (source == null || !this.images.collect(source, nameColor(stack), custom != null ? 16 : 0) || !this.images.matches(name, true)) {
            return name;
        }
        if (this.showImages && name.indexOf('\n') < 0 && this.glyphs.hasNegativeAdvance(this.images.parts())) {
            GeyserTooltipName layers = GeyserTooltipName.create(this.glyphs, this.images.parts(), this.locale);
            if (layers != null) {
                this.nameLayout = layers.layout();
                this.images.icons().addAll(layers.entries());
                return layers.text();
            }
        }
        return this.images.replace(name, 0);
    }

    @Nullable
    private String[] replaceLore(List<?> source, List<String> lore, int y) {
        String[] result = null;
        // Geyser 会在 Lore 前插入 Java 独有的附魔，末尾追加属性和耐久。只替换能与原组件对上的行。
        int extra = lore.size() - source.size();
        int offset = 0;
        int next = 0;
        for (int i = 0; i < lore.size(); i++) {
            String line = lore.get(i);
            if (this.glyphs.mayNeedInlineLayout(line)) {
                for (int shift = offset; shift <= Math.min(i - next, extra); shift++) {
                    int index = i - shift;
                    if (index < source.size() && this.images.collect(source.get(index)) && this.images.matches(line, false)) {
                        String rendered = this.images.replace(line, y);
                        if (rendered != line) {
                            if (result == null) {
                                result = lore.toArray(new String[lore.size()]);
                            }
                            result[i] = rendered;
                        }
                        offset = shift;
                        next = index + 1;
                        break;
                    }
                }
            }
            y += height(line);
        }
        this.contentHeight = y;
        return result;
    }

    private static int height(String line) {
        int height = LINE_HEIGHT;
        for (int i = line.indexOf('\n'); i >= 0; i = line.indexOf('\n', i + 1)) {
            height += LINE_HEIGHT;
        }
        return height;
    }
}
