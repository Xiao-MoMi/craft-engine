package net.momirealms.craftengine.bedrock.geyser.item;

import net.momirealms.craftengine.bedrock.geyser.proxy.text.AdventureKeyProxy;
import net.momirealms.craftengine.bedrock.text.BedrockTooltip;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.protocol.bedrock.data.inventory.ItemData;
import org.geysermc.geyser.inventory.AnvilContainer;
import org.geysermc.geyser.inventory.GeyserItemStack;
import org.geysermc.geyser.item.type.Item;
import org.geysermc.geyser.item.type.MapItem;
import org.geysermc.geyser.item.type.PlayerHeadItem;
import org.geysermc.geyser.item.type.PotionItem;
import org.geysermc.geyser.item.type.TippedArrowItem;
import org.geysermc.geyser.item.type.WrittenBookItem;
import org.geysermc.geyser.session.GeyserSession;
import org.geysermc.geyser.text.MinecraftLocale;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponentTypes;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.TooltipDisplay;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

final class GeyserTooltipStyles {

    private GeyserTooltipStyles() {
    }

    @Nullable
    static String prefix(GeyserItemStack stack, Map<String, String> styles) {
        Object key = stack.getComponent(DataComponentTypes.TOOLTIP_STYLE);
        if (key == null) {
            return null;
        }
        TooltipDisplay display = stack.getComponent(DataComponentTypes.TOOLTIP_DISPLAY);
        if (display != null && display.hideTooltip()) {
            return null;
        }
        return styles.get(AdventureKeyProxy.INSTANCE.asString(key));
    }

    static ItemData apply(ItemData item, GeyserItemStack stack, String prefix, String locale) {
        NbtMap tag = item.getTag() == null ? NbtMap.EMPTY : item.getTag();
        NbtMap display = tag.getCompound("display");
        String name = display.containsKey("Name") ? display.getString("Name") : localizedName(stack, locale);
        if (name == null || name.isEmpty() || name.startsWith(prefix)) {
            return item;
        }
        NbtMap named = display.toBuilder().putString("Name", prefix + name).build();
        return item.toBuilder().tag(tag.toBuilder().putCompound("display", named).build()).build();
    }

    static boolean marked(ItemData item) {
        NbtMap tag = item.getTag();
        return tag != null && tag.getCompound("display").getString("Name").startsWith(BedrockTooltip.MARKER);
    }

    static String restoreAnvilName(String name, GeyserSession session, Map<String, String> styles) {
        if (!name.startsWith(BedrockTooltip.MARKER) || !(session.getOpenInventory() instanceof AnvilContainer anvil)) {
            return name;
        }
        GeyserItemStack input = anvil.getInput();
        String prefix = prefix(input, styles);
        if (prefix == null || !name.startsWith(prefix)) {
            return name;
        }
        String text = name.substring(prefix.length());
        return anvil.bedrockInputName(session).isEmpty() && text.equals(localizedName(input, session.locale())) ? "" : text;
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
