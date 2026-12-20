package net.momirealms.craftengine.core.pack.bedrock.output;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.Strictness;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;
import net.momirealms.craftengine.bedrock.RegistrationPlanKind;
import net.momirealms.craftengine.core.pack.bedrock.item.PlayerHeadIndex;
import net.momirealms.craftengine.core.util.GsonHelper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import static net.momirealms.craftengine.bedrock.BedrockPackLayout.*;

public final class BedrockRegistrationPlans {
    private static final TypeAdapter<JsonElement> JSON = GsonHelper.get().getAdapter(JsonElement.class);
    private final Set<String> geometries = new HashSet<>();
    private final Set<String> items = new HashSet<>();
    private final Set<String> blocks = new HashSet<>();
    private final PlayerHeadIndex playerHeads = new PlayerHeadIndex();
    private Map<String, String> geometryAliases = Map.of();

    Set<String> geometries() {
        return this.geometries;
    }

    Set<String> items() {
        return this.items;
    }

    Set<String> blocks() {
        return this.blocks;
    }

    public PlayerHeadIndex playerHeads() {
        return this.playerHeads;
    }

    void geometryAliases(Map<String, String> aliases) {
        this.geometries.clear();
        this.geometryAliases = aliases;
    }

    public void collectItem(JsonObject entry) {
        this.collectId(entry, BEDROCK_IDENTIFIER);
        for (JsonElement branch : entry.getAsJsonArray(VARIANTS)) {
            JsonObject variant = branch.getAsJsonObject();
            this.collectId(variant, BEDROCK_IDENTIFIER);
            this.collectId(variant, HEAD_IDENTIFIER);
        }
    }

    private void collectId(JsonObject object, String key) {
        JsonElement value = object.get(key);
        if (value != null && value.getAsString().startsWith(ID_PREFIX)) {
            this.items.add(value.getAsString());
        }
    }

    public void collectBlock(JsonObject entry, boolean protection) {
        BedrockResourceSharing.collectStrings(entry.get(GEOMETRY), this.geometries);
        if (protection) {
            String name = entry.get(NAME).getAsString();
            if (name.startsWith(PATH_PREFIX)) {
                this.blocks.add(name);
            }
        }
    }

    public static JsonWriter open(Path file, RegistrationPlanKind kind) throws IOException {
        JsonWriter writer = GsonHelper.treeWriter(Files.newBufferedWriter(file));
        writer.setSerializeNulls(kind == RegistrationPlanKind.ITEM);
        writer.setStrictness(Strictness.STRICT);
        return writer;
    }

    public static void begin(JsonWriter writer, RegistrationPlanKind kind) throws IOException {
        writer.beginObject();
        writer.name(KIND).value(kind.id());
        writer.name(FORMAT_VERSION).value(kind.formatVersion());
    }

    public static void write(JsonWriter writer, JsonElement value) throws IOException {
        JSON.write(writer, value);
    }

    void finishBlocks(Path data, Map<String, String> names, Map<String, String> materials, Map<String, String> resources) throws IOException {
        if (this.geometryAliases.isEmpty() && names.isEmpty() && materials.isEmpty() && resources.isEmpty()) {
            return;
        }
        rewrite(data, RegistrationPlanKind.BLOCK, entry -> {
            GsonHelper.replaceStringValues(entry, GEOMETRY, this.geometryAliases);
            GsonHelper.replaceStringValues(entry, NAME, names);
            GsonHelper.replaceStringValues(entry, MATERIALS, materials);
            if (!resources.isEmpty()) {
                GsonHelper.replaceStringValues(entry, resources);
            }
        });
    }

    // 注册计划先写入当前生成的工作区。共享和保护映射全部确定后，逐条应用，避免重复加载整份计划。
    static void rewrite(Path data, RegistrationPlanKind kind, Consumer<JsonObject> transform) throws IOException {
        Path file = data.resolve(kind.file());
        Path output = file.resolveSibling(file.getFileName() + ".tmp");
        try (JsonReader reader = new JsonReader(Files.newBufferedReader(file));
             JsonWriter writer = open(output, kind)) {
            reader.setStrictness(Strictness.STRICT);
            reader.beginObject();
            writer.beginObject();
            while (reader.hasNext()) {
                String name = reader.nextName();
                writer.name(name);
                if (name.equals(ENTRIES) || name.equals(VANILLA_OVERRIDES)) {
                    reader.beginArray();
                    writer.beginArray();
                    while (reader.hasNext()) {
                        JsonObject entry = JSON.read(reader).getAsJsonObject();
                        transform.accept(entry);
                        JSON.write(writer, entry);
                    }
                    reader.endArray();
                    writer.endArray();
                } else if (reader.peek() == JsonToken.BEGIN_OBJECT) {
                    reader.beginObject();
                    writer.beginObject();
                    while (reader.hasNext()) {
                        writer.name(reader.nextName());
                        JSON.write(writer, JSON.read(reader));
                    }
                    reader.endObject();
                    writer.endObject();
                } else {
                    JSON.write(writer, JSON.read(reader));
                }
            }
            reader.endObject();
            writer.endObject();
        }
        Files.move(output, file, StandardCopyOption.REPLACE_EXISTING);
    }
}
