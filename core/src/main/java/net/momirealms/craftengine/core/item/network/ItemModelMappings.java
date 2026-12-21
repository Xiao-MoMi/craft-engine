package net.momirealms.craftengine.core.item.network;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.Key;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;

public final class ItemModelMappings {
    private static volatile Map<Key, Key> cached = Map.of();
    private static volatile Map<Key, Key> active = Map.of();
    private static Map<Key, Key> pending;

    private ItemModelMappings() {
    }

    public static void setMappings(Map<Key, Key> mappings) {
        pending = Map.copyOf(mappings);
    }

    public static Map<Key, Key> getMappings() {
        return cached;
    }

    public static Map<Key, Key> activeMappings() {
        return active;
    }

    public static void finishGeneration(boolean success) {
        // 混淆器在临时 ZIP 写完时提交映射，只有替换目标文件成功后才能用于发包。
        Map<Key, Key> generated = pending;
        pending = null;
        if (!success) {
            return;
        }
        if (generated != null) {
            cached = generated;
        }
        active = generated == null ? Map.of() : generated;
    }

    public static void load(Path path) throws IOException {
        JsonObject data = Files.isRegularFile(path) ? GsonHelper.readJsonObjectFromFile(path) : null;
        if (data == null) {
            cached = Map.of();
            active = Map.of();
            return;
        }
        // 旧版直接保存模型 ID 到混淆 ID 的映射，首次重新打包前沿用原来的生效状态。
        JsonObject entries = data.get("mappings") instanceof JsonObject nested ? nested : data;
        Map<Key, Key> mappings = HashMap.newHashMap(entries.size());
        for (Map.Entry<String, JsonElement> entry : entries.entrySet()) {
            if (entry.getValue() instanceof JsonPrimitive value && value.isString()) {
                mappings.put(Key.of(entry.getKey()), Key.of(value.getAsString()));
            }
        }
        cached = Map.copyOf(mappings);
        boolean enabled = !data.has("active") || data.get("active").getAsBoolean();
        active = enabled ? cached : Map.of();
    }

    public static void save(Path path) throws IOException {
        if (cached.isEmpty() && !Files.exists(path)) {
            return;
        }
        Path directory = Files.createDirectories(path.toAbsolutePath().getParent());
        JsonObject data = new JsonObject();
        data.addProperty("active", !active.isEmpty());
        JsonObject mappings = new JsonObject();
        cached.forEach((original, mapped) -> mappings.addProperty(original.asString(), mapped.asString()));
        data.add("mappings", mappings);
        Path temporary = Files.createTempFile(directory, "item-model-", ".tmp");
        try {
            GsonHelper.writeJsonFile(data, temporary);
            Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
