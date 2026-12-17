package net.momirealms.craftengine.bedrock.geyser.item;

import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayer;
import net.momirealms.craftengine.bedrock.geyser.proxy.text.AdventureKeyProxy;
import net.momirealms.craftengine.bedrock.text.BedrockTooltip;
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

    @Nullable
    static String prefix(GeyserItemStack stack, Map<String, String> styles) {
        Object key = stack.getComponent(DataComponentTypes.TOOLTIP_STYLE);
        String prefix = key == null ? null : styles.get(AdventureKeyProxy.INSTANCE.asString(key));
        if (prefix == null) {
            prefix = styles.get(BedrockTooltip.DEFAULT_STYLE);
            DataComponents patch = stack.getComponents();
            if (prefix == null || patch == null || !(patch.contains(DataComponentTypes.CUSTOM_NAME)
                    || patch.contains(DataComponentTypes.ITEM_NAME) || patch.contains(DataComponentTypes.LORE))) {
                return null;
            }
        }
        TooltipDisplay display = stack.getComponent(DataComponentTypes.TOOLTIP_DISPLAY);
        if (display != null && display.hideTooltip()) {
            return null;
        }
        return prefix;
    }

    static ItemData apply(ItemData item, GeyserItemStack stack, String prefix, GeyserPlayer player) {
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
        String text = name.substring(length);
        String original = anvil.bedrockInputName(session);
        if (original.isEmpty()) {
            return text.equals(localizedName(input, session.locale())) ? "" : text;
        }
        // 客户端可能先用背包里的占位名称填充铁砧，只有未编辑的名称才还原为原文。
        if (player.tooltipStyles().containsKey(BedrockTooltip.DEFAULT_STYLE) && player.glyphs().mayContainImage(original)) {
            GeyserTooltipImages images = new GeyserTooltipImages(player.glyphs(), session.locale(), length > prefix.length());
            if (text.equals(images.replaceName(input, original))) {
                return original;
            }
        }
        return text;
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
