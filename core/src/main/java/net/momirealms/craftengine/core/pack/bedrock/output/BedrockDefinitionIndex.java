package net.momirealms.craftengine.core.pack.bedrock.output;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.momirealms.craftengine.core.pack.bedrock.item.render.BedrockItemUseScripts;
import net.momirealms.craftengine.core.util.GsonHelper;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

final class BedrockDefinitionIndex {
    final BedrockItemUseScripts useScripts = new BedrockItemUseScripts();
    final BedrockAttachableTemplates templates = new BedrockAttachableTemplates(this.useScripts);
    final Map<Path, List<BedrockItemAssets.Entry>> geometryEntries = new HashMap<>();
    final Map<Path, GeometryShard> geometryShards = new HashMap<>();
    final Map<String, JsonObject> attachables = new LinkedHashMap<>();
    final Set<String> dirtyAttachables = new LinkedHashSet<>();
    final Set<String> indexedFiles = new HashSet<>();
    final Object2IntOpenHashMap<String> occurrences = new Object2IntOpenHashMap<>();

    void indexGeometry(Path pack, Path file, JsonObject header, JsonArray definitions, @Nullable BitSet removed) {
        int count = definitions.size() - (removed == null ? 0 : removed.cardinality());
        if (count == 0) {
            return;
        }
        this.index(pack.relativize(file).toString().replace('\\', '/'), header);
        List<String> identifiers = new ArrayList<>(count);
        for (int i = 0; i < definitions.size(); i++) {
            if (removed != null && removed.get(i)) {
                continue;
            }
            JsonObject definition = definitions.get(i).getAsJsonObject();
            String id = definition.getAsJsonObject("description").get("identifier").getAsString();
            identifiers.add(id);
            this.useScripts.index("minecraft:geometry", id, definition);
            this.collect(definition);
        }
        this.geometryShards.put(file, new GeometryShard(header, identifiers));
    }

    void index(String path, JsonElement document) {
        this.indexedFiles.add(path);
        this.collect(document);
    }

    private void collect(JsonElement value) {
        if (value instanceof JsonObject object) {
            for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
                this.collect(entry.getKey());
                this.collect(entry.getValue());
            }
        } else if (value.isJsonArray()) {
            for (JsonElement element : value.getAsJsonArray()) {
                this.collect(element);
            }
        } else if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
            this.collect(value.getAsString());
        }
    }

    private void collect(String text) {
        if (text.contains("animation.ce.") || text.contains("controller.render.ce.")) {
            this.occurrences.addTo(text, 1);
        }
    }

    void flushAttachables(Path pack) throws IOException {
        for (String path : this.dirtyAttachables) {
            GsonHelper.writeJsonFile(this.attachables.get(path), pack.resolve(path));
        }
        this.dirtyAttachables.clear();
    }

    record GeometryShard(JsonObject header, List<String> identifiers) {
    }
}
