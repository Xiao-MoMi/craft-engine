package net.momirealms.craftengine.bedrock.geyser.pack;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.momirealms.craftengine.bedrock.BedrockPackLayout;
import net.momirealms.craftengine.bedrock.geyser.locale.GeyserTranslationManager;
import net.momirealms.craftengine.bedrock.geyser.proxy.registry.type.ItemMappingsProxy;
import org.cloudburstmc.protocol.bedrock.data.definitions.ItemDefinition;
import org.geysermc.geyser.api.pack.ResourcePack;
import org.geysermc.geyser.registry.Registries;
import org.geysermc.geyser.registry.Registry;
import org.geysermc.geyser.registry.type.ItemMappings;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Predicate;

public final class GeyserSharedPacks {
    private GeyserSharedPacks() {
    }

    @SuppressWarnings("unchecked")
    public static Map<ItemMappings, ResourcePack> createPacks(GeyserPackMetadata pack, Map<String, byte[]> heads, Predicate<String> usesBlockIcon) {
        // Geyser relocates fastutil on Spigot. Access both registries through java.util.Map.
        Map<?, ItemMappings> palettes = (Map<?, ItemMappings>) ((Registry<?>) Registries.ITEMS).get();
        try {
            return build(pack, heads, palettes.values(), usesBlockIcon);
        } catch (IOException | RuntimeException exception) {
            GeyserTranslationManager.warn("extension.pocket_packs_failed", exception);
        }
        if (heads.isEmpty()) {
            return Map.of();
        }
        ResourcePack fallback;
        try {
            fallback = headsOnly(pack, heads);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        Map<ItemMappings, ResourcePack> packs = new IdentityHashMap<>();
        for (ItemMappings palette : palettes.values()) {
            packs.put(palette, fallback);
        }
        return packs;
    }

    static Map<ItemMappings, ResourcePack> build(GeyserPackMetadata pack, Map<String, byte[]> heads, Collection<ItemMappings> palettes, Predicate<String> usesBlockIcon) throws IOException {
        JsonObject screens;
        try (InputStream input = GeyserSharedPacks.class.getResourceAsStream("/pocket_item_slots.json")) {
            if (input == null) {
                throw new IOException("Missing pocket_item_slots.json");
            }
            screens = JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8)).getAsJsonObject();
        }
        // 只有 ui_common.json 依赖协议的运行时 ID，其他文件只编码一次。
        JsonObject template = screens.remove(BedrockPackLayout.UI_COMMON).getAsJsonObject();
        Map<String, byte[]> files = pack.newFiles();
        files.putAll(heads);
        screens.entrySet().forEach(file -> files.put(file.getKey(), file.getValue().toString().getBytes(StandardCharsets.UTF_8)));
        Map<ItemMappings, ResourcePack> packs = new IdentityHashMap<>();
        Map<BitSet, ResourcePack> variants = new HashMap<>();
        for (ItemMappings mappings : palettes) {
            BitSet ids = blockIcons(mappings, usesBlockIcon);
            if (ids.isEmpty() && heads.isEmpty()) {
                continue;
            }
            ResourcePack variant = variants.get(ids);
            if (variant == null) {
                if (ids.isEmpty()) {
                    variant = headsOnly(pack, heads);
                } else {
                    template.getAsJsonObject("ce_pocket_block_margin").add("property_bag", blockMask(ids));
                    files.put(BedrockPackLayout.UI_COMMON, template.toString().getBytes(StandardCharsets.UTF_8));
                    variant = GeyserMemoryPack.create(files, pack.metadata());
                }
                variants.put(ids, variant);
            }
            packs.put(mappings, variant);
        }
        return packs;
    }

    private static ResourcePack headsOnly(GeyserPackMetadata pack, Map<String, byte[]> heads) throws IOException {
        Map<String, byte[]> files = pack.newFiles();
        files.putAll(heads);
        return GeyserMemoryPack.create(files, pack.metadata());
    }

    @SuppressWarnings("unchecked")
    private static BitSet blockIcons(ItemMappings mappings, Predicate<String> usesBlockIcon) {
        BitSet ids = new BitSet();
        Map<?, ItemDefinition> definitions = (Map<?, ItemDefinition>) ItemMappingsProxy.INSTANCE.itemDefinitions(mappings);
        for (ItemDefinition item : definitions.values()) {
            if (usesBlockIcon.test(item.getIdentifier())) {
                ids.set(item.getRuntimeId());
            }
        }
        return ids;
    }

    private static JsonObject blockMask(BitSet ids) {
        int first = ids.nextSetBit(0);
        int end = ids.length();
        StringBuilder mask = new StringBuilder(end - first);
        // JSON UI can read a character by formatting a prefix whose length is the relative runtime ID plus one.
        for (int id = first; id < end; id++) {
            mask.append(ids.get(id) ? '1' : '0');
        }
        JsonObject lookup = new JsonObject();
        lookup.addProperty("#ce_first", first);
        lookup.addProperty("#ce_end", end);
        lookup.addProperty("#ce_mask", mask.toString());
        return lookup;
    }
}
