package net.momirealms.craftengine.bedrock.geyser.item;

import net.momirealms.craftengine.bedrock.geyser.glyph.GeyserGlyphData;
import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayer;
import net.momirealms.craftengine.bedrock.geyser.proxy.text.AdventureKeyProxy;
import net.momirealms.craftengine.bedrock.text.BedrockTooltip;
import net.momirealms.craftengine.bedrock.text.ContainerTitleLayout;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.protocol.bedrock.data.inventory.ItemData;
import org.geysermc.geyser.inventory.AnvilContainer;
import org.geysermc.geyser.inventory.GeyserItemStack;
import org.geysermc.geyser.item.type.*;
import org.geysermc.geyser.session.GeyserSession;
import org.geysermc.geyser.text.MinecraftLocale;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponentTypes;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponents;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.TooltipDisplay;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

final class GeyserTooltipStyles {

    private GeyserTooltipStyles() {
    }

    static boolean hasTextComponents(GeyserItemStack stack) {
        DataComponents patch = stack.getComponents();
        return patch != null && (patch.contains(DataComponentTypes.CUSTOM_NAME) || patch.contains(DataComponentTypes.ITEM_NAME) || patch.contains(DataComponentTypes.LORE));
    }

    @Nullable
    static String prefix(GeyserItemStack stack, Map<String, String> styles) {
        if (styles.isEmpty()) {
            return null;
        }
        Object key = stack.getComponent(DataComponentTypes.TOOLTIP_STYLE);
        String prefix = key == null ? null : styles.get(AdventureKeyProxy.INSTANCE.asString(key));
        if (prefix == null) {
            prefix = styles.get(BedrockTooltip.DEFAULT_STYLE);
            if (prefix == null || !hasTextComponents(stack)) {
                return null;
            }
        }
        TooltipDisplay display = stack.getComponent(DataComponentTypes.TOOLTIP_DISPLAY);
        if (display != null && display.hideTooltip()) {
            return null;
        }
        return prefix;
    }

    static ItemData apply(ItemData item, GeyserItemStack stack, GeyserPlayer player, @Nullable String prefix, @Nullable GeyserGlyphData glyphs) {
        ItemData styled = prefix == null ? item : applyStyle(item, stack, prefix, player);
        return glyphs == null ? styled : GeyserTooltipImages.applyGlyphs(styled, stack, glyphs, player.session().locale());
    }

    private static ItemData applyStyle(ItemData item, GeyserItemStack stack, String prefix, GeyserPlayer player) {
        NbtMap tag = item.getTag() == null ? NbtMap.EMPTY : item.getTag();
        NbtMap display = tag.getCompound("display");
        String name = display.containsKey("Name") ? display.getString("Name") : localizedName(stack, player.session().locale());
        if (name == null || name.isEmpty() || name.startsWith(BedrockTooltip.MARKER)) {
            return item;
        }
        String ordinary = player.tooltipStyles().get(BedrockTooltip.DEFAULT_STYLE);
        NbtMap named = ordinary == null ? null : GeyserTooltipImages.render(tag, stack, name, prefix, player);
        if (named == null) {
            if (prefix.equals(ordinary)) {
                return item;
            }
            named = display.toBuilder().putString("Name", prefix + name).build();
        }
        return item.toBuilder().tag(tag.toBuilder().putCompound("display", named).build()).build();
    }

    static boolean marked(ItemData item) {
        NbtMap tag = item.getTag();
        return tag != null && tag.getCompound("display").getString("Name").startsWith(BedrockTooltip.MARKER);
    }

    static String restoreAnvilName(String name, GeyserPlayer player) {
        GeyserSession session = player.session();
        if (!name.startsWith(BedrockTooltip.MARKER) || !(session.getOpenInventory() instanceof AnvilContainer anvil)) {
            return name;
        }
        GeyserItemStack input = anvil.getInput();
        String prefix = prefix(input, player.tooltipStyles());
        int length = BedrockTooltip.prefixLength(name);
        if (prefix == null || length == 0 || !name.regionMatches(0, prefix, 0, prefix.length() - 2)) {
            return name;
        }
        String original = anvil.bedrockInputName(session);
        GeyserSelectedItemHandler inventory = player.inventoryItems();
        String displayed = inventory == null ? null : inventory.displayedName(input.getNetId());
        if (name.equals(displayed)) {
            return original;
        }
        String text = name.substring(length);
        if (original.isEmpty()) {
            return text.equals(localizedName(input, session.locale())) ? "" : text;
        }
        if (displayed != null && displayed.regionMatches(0, name, 0, length)) {
            String rendered = displayed.substring(length);
            // 只移除背包中实际显示过的药水附加行，物品名本身可以包含换行。
            int suffix = rendered.indexOf('\n');
            if (suffix >= 0 && input.getComponent(DataComponentTypes.POTION_CONTENTS) != null) {
                for (int line = original.indexOf('\n'); line >= 0 && suffix >= 0; line = original.indexOf('\n', line + 1)) {
                    suffix = rendered.indexOf('\n', suffix + 1);
                }
                if (suffix >= 0) {
                    String effects = rendered.substring(suffix);
                    int start = text.lastIndexOf(effects);
                    if (start >= 0) {
                        text = text.substring(0, start) + text.substring(start + effects.length());
                    }
                }
            }
            return editedName(text, rendered, original);
        }
        // 物品进入铁砧时网络 ID 可能已变化。用原组件重建背包名称，识别未编辑的回传结果。
        if (player.tooltipStyles().containsKey(BedrockTooltip.DEFAULT_STYLE) && player.glyphs().mayNeedInlineLayout(original)) {
            GeyserTooltipImages images = new GeyserTooltipImages(player.glyphs(), session.locale(), length > prefix.length());
            String rendered = images.replaceName(input, original);
            if (text.equals(rendered)) {
                return original;
            }
            return editedName(text, rendered, original);
        }
        return text;
    }

    private static String editedName(String text, String rendered, String original) {
        if (rendered.equals(original)) {
            return text;
        }
        if (rendered.endsWith(BedrockTooltip.NAME_END)) {
            return text.replace(BedrockTooltip.NAME_END, "");
        }
        StringBuilder result = null;
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            char code = text.charAt(i);
            if (code >= ContainerTitleLayout.SPACER_FIRST && code < ContainerTitleLayout.SPACER_FIRST + ContainerTitleLayout.MAX_SPACER - 1
                    && rendered.indexOf(code) >= 0 && original.indexOf(code) < 0) {
                if (result == null) {
                    result = new StringBuilder(text.length());
                }
                result.append(text, start, i);
                start = i + 1;
            }
        }
        return result == null ? text : result.append(text, start, text.length()).toString();
    }

    @Nullable
    private static String localizedName(GeyserItemStack stack, String locale) {
        Item item = stack.asItem();
        if (item instanceof PotionItem
                || item instanceof TippedArrowItem
                || item instanceof PlayerHeadItem
                || item instanceof MapItem
                || item instanceof WrittenBookItem
                || GeyserVanillaItemNames.nameKey(item.javaIdentifier().toString()) == null) {
            return null;
        }
        String key = item.translationKey();
        String translated = MinecraftLocale.getLocaleStringIfPresent(key, locale);
        return translated == null || translated.isBlank() || translated.equals(key) || translated.indexOf('%') >= 0 ? null : translated;
    }
}
