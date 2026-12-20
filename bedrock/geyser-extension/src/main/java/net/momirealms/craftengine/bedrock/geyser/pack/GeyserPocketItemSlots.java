package net.momirealms.craftengine.bedrock.geyser.pack;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.momirealms.craftengine.bedrock.BedrockPackLayout;
import net.momirealms.craftengine.bedrock.BedrockPlayerPack;
import net.momirealms.craftengine.bedrock.geyser.proxy.registry.type.ItemMappingsProxy;
import org.cloudburstmc.protocol.bedrock.data.definitions.ItemDefinition;
import org.geysermc.geyser.api.pack.ResourcePack;
import org.geysermc.geyser.registry.Registries;
import org.geysermc.geyser.registry.Registry;
import org.geysermc.geyser.registry.type.ItemMappings;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Predicate;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class GeyserPocketItemSlots {
    private static final String ICON = "pack_icon.png";

    private GeyserPocketItemSlots() {
    }

    @SuppressWarnings("unchecked")
    public static Map<ItemMappings, ResourcePack> createPacks(Path mainPack, Predicate<String> usesBlockIcon, BedrockPlayerPack metadata) throws IOException {
        JsonObject screens;
        try (InputStream input = GeyserPocketItemSlots.class.getResourceAsStream("/pocket_item_slots.json")) {
            if (input == null) {
                throw new IOException("Missing pocket_item_slots.json");
            }
            screens = JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8)).getAsJsonObject();
        }
        // 只有 ui_common.json 依赖协议的运行时 ID，其他文件只编码一次。
        JsonObject template = screens.remove(BedrockPackLayout.UI_COMMON).getAsJsonObject();
        Map<String, byte[]> files = new LinkedHashMap<>();
        try (ZipFile archive = new ZipFile(mainPack.toFile())) {
            ZipEntry entry = archive.getEntry(ICON);
            if (entry != null) {
                try (InputStream input = archive.getInputStream(entry)) {
                    files.put(ICON, input.readAllBytes());
                }
            }
        }
        screens.entrySet().forEach(file -> files.put(file.getKey(), file.getValue().toString().getBytes(StandardCharsets.UTF_8)));
        Map<ItemMappings, ResourcePack> packs = new IdentityHashMap<>();
        // Geyser relocates fastutil on Spigot. Access both registries through java.util.Map.
        Map<?, ItemMappings> palettes = (Map<?, ItemMappings>) ((Registry<?>) Registries.ITEMS).get();
        for (ItemMappings mappings : palettes.values()) {
            BitSet ids = new BitSet();
            Map<?, ItemDefinition> definitions = (Map<?, ItemDefinition>) ItemMappingsProxy.INSTANCE.itemDefinitions(mappings);
            for (ItemDefinition item : definitions.values()) {
                if (usesBlockIcon.test(item.getIdentifier())) {
                    ids.set(item.getRuntimeId());
                }
            }
            if (ids.isEmpty()) {
                continue;
            }
            // 基岩版会叠加各包的 modifications，附加包只写槽位相关的修改。
            JsonObject common = template.deepCopy();
            common.getAsJsonObject("ce_pocket_block_margin").add("property_bag", blockMask(ids));
            files.put(BedrockPackLayout.UI_COMMON, common.toString().getBytes(StandardCharsets.UTF_8));
            packs.put(mappings, GeyserMemoryPack.create(files, metadata));
        }
        return packs;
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
