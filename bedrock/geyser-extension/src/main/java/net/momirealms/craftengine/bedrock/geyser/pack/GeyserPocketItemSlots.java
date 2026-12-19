package net.momirealms.craftengine.bedrock.geyser.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.momirealms.craftengine.bedrock.BedrockPackFiles;
import net.momirealms.craftengine.bedrock.BedrockPackLayout;
import net.momirealms.craftengine.bedrock.BedrockPlayerPack;
import net.momirealms.craftengine.bedrock.geyser.proxy.registry.type.ItemMappingsProxy;
import net.momirealms.craftengine.bedrock.text.BedrockHeadPortrait;
import org.cloudburstmc.protocol.bedrock.data.definitions.ItemDefinition;
import org.geysermc.geyser.api.pack.ResourcePack;
import org.geysermc.geyser.registry.Registries;
import org.geysermc.geyser.registry.Registry;
import org.geysermc.geyser.registry.type.ItemMappings;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.Predicate;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

public final class GeyserPocketItemSlots {
    private static final String ICON = "pack_icon.png";

    private GeyserPocketItemSlots() {
    }

    @SuppressWarnings("unchecked")
    public static Map<ItemMappings, ResourcePack> createPacks(Path mainPack, Predicate<String> usesBlockIcon, Map<String, BedrockHeadPortrait> portraits, BedrockPlayerPack metadata) throws IOException {
        JsonObject screens;
        try (InputStream input = GeyserPocketItemSlots.class.getResourceAsStream("/pocket_item_slots.json")) {
            if (input == null) {
                throw new IOException("Missing pocket_item_slots.json");
            }
            screens = JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8)).getAsJsonObject();
        }
        // 只有 ui_common.json 依赖协议的运行时 ID，其他文件只编码一次。
        JsonObject template = screens.remove(BedrockPackLayout.UI_COMMON).getAsJsonObject();
        template.add("ce_pocket_native_slot", template.get("ce_pocket_block_slot").deepCopy());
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
            SortedMap<Integer, BedrockHeadPortrait> models = new TreeMap<>();
            Map<?, ItemDefinition> definitions = (Map<?, ItemDefinition>) ItemMappingsProxy.INSTANCE.itemDefinitions(mappings);
            for (ItemDefinition item : definitions.values()) {
                BedrockHeadPortrait portrait = portraits.get(item.getIdentifier());
                if (portrait != null) {
                    models.put(item.getRuntimeId(), portrait);
                } else if (usesBlockIcon.test(item.getIdentifier())) {
                    ids.set(item.getRuntimeId());
                }
            }
            if (ids.isEmpty() && models.isEmpty()) {
                continue;
            }
            // 基岩版会叠加各包的 modifications，附加包只写槽位相关的修改。
            JsonObject common = template.deepCopy();
            common.getAsJsonObject("ce_pocket_block_margin").add("property_bag", blockMask(ids));
            if (!models.isEmpty()) {
                GeyserContainerPortraits.apply(common, models);
            }
            files.put(BedrockPackLayout.UI_COMMON, common.toString().getBytes(StandardCharsets.UTF_8));
            packs.put(mappings, createPack(files, metadata));
        }
        return packs;
    }

    private static JsonObject blockMask(BitSet ids) {
        int first = ids.isEmpty() ? 0 : ids.nextSetBit(0);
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

    private static ResourcePack createPack(Map<String, byte[]> files, BedrockPlayerPack metadata) throws IOException {
        byte[] manifest = manifest(metadata, files).toString().getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(32 * 1024);
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            writeEntry(zip, "manifest.json", manifest);
            for (Map.Entry<String, byte[]> file : files.entrySet()) {
                writeEntry(zip, file.getKey(), file.getValue());
            }
        }
        return ResourcePack.create(new GeyserMemoryPackCodec(bytes.toByteArray(), manifest));
    }

    private static void writeEntry(ZipOutputStream zip, String name, byte[] contents) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        entry.setTime(0L);
        zip.putNextEntry(entry);
        zip.write(contents);
        zip.closeEntry();
    }

    private static JsonObject manifest(BedrockPlayerPack metadata, Map<String, byte[]> files) {
        JsonObject manifest = JsonParser.parseString("""
                {"format_version":2,"header":{
                "version":[1,0,0],"min_engine_version":[1,21,0]},"modules":[{"type":"resources","version":[1,0,0]}]}
                """).getAsJsonObject();
        JsonObject header = manifest.getAsJsonObject("header");
        header.addProperty("name", metadata.name());
        header.addProperty("description", metadata.description());
        MessageDigest digest = BedrockPackFiles.sha256();
        digest.update(manifest.toString().getBytes(StandardCharsets.UTF_8));
        files.forEach((name, data) -> {
            digest.update(name.getBytes(StandardCharsets.UTF_8));
            digest.update(data);
        });
        UUID uuid = UUID.nameUUIDFromBytes(digest.digest());
        header.addProperty("uuid", uuid.toString());
        UUID module = UUID.nameUUIDFromBytes(("module/" + uuid).getBytes(StandardCharsets.US_ASCII));
        JsonArray modules = manifest.getAsJsonArray("modules");
        modules.get(0).getAsJsonObject().addProperty("uuid", module.toString());
        return manifest;
    }
}
