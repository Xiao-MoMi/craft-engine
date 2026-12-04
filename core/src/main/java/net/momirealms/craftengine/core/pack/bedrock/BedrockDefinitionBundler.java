package net.momirealms.craftengine.core.pack.bedrock;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.core.pack.bedrock.item.render.BedrockItemUseScripts;
import net.momirealms.craftengine.core.util.GsonHelper;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

import static net.momirealms.craftengine.bedrock.BedrockPackLayout.NAMESPACE;

public final class BedrockDefinitionBundler {
    static final String BLOCK_MODELS = "models/blocks";
    static final String ENTITY_MODELS = "models/entity";
    private static final List<DefinitionType> TYPES = List.of(
            new DefinitionType(BLOCK_MODELS, "minecraft:geometry", ".geo.json"),
            new DefinitionType(ENTITY_MODELS, "minecraft:geometry", ".geo.json"),
            new DefinitionType("animations", "animations", ".animation.json"),
            new DefinitionType("render_controllers", "render_controllers", ".render_controllers.json"),
            new DefinitionType("animation_controllers", "animation_controllers", ".animation_controllers.json")
    );

    private BedrockDefinitionBundler() {
    }

    public static void bundle(Path root) throws IOException {
        bundle(root, new BedrockDefinitionIndex(), false);
    }

    static Map<String, JsonObject> bundle(Path root, BedrockDefinitionIndex index, boolean protection) throws IOException {
        Map<String, JsonObject> deferred = new LinkedHashMap<>();
        BedrockItemUseScripts useScripts = new BedrockItemUseScripts();
        for (DefinitionType type : TYPES) {
            Path directory = root.resolve(type.directory());
            if (Files.exists(directory)) {
                // 普通模式只暂存动画，保护模式还需改写其他合并文件的资源标识。
                bundleType(directory, type, index, protection || type.key().equals("animations") ? deferred : null, useScripts);
            }
        }
        index.templates.trimWith(useScripts);
        if (index.attachables.isEmpty()) {
            useScripts.trimAttachables(root.resolve("attachables").resolve(NAMESPACE));
        } else {
            for (Map.Entry<String, JsonObject> entry : index.attachables.entrySet()) {
                if (entry.getKey().startsWith("attachables/" + NAMESPACE + "/")
                        && useScripts.trimUnused(entry.getValue().getAsJsonObject("minecraft:attachable").getAsJsonObject("description"))) {
                    index.dirtyAttachables.add(entry.getKey());
                }
            }
        }
        if (!protection) {
            BedrockAttachableSharing.writeSharedPoses(root, deferred, index);
            index.flushAttachables(root);
            return Map.of();
        }
        return deferred;
    }

    private static void bundleType(Path directory, DefinitionType type, BedrockDefinitionIndex index,
                                   @Nullable Map<String, JsonObject> deferred, BedrockItemUseScripts useScripts) throws IOException {
        List<Path> files;
        try (Stream<Path> paths = Files.walk(directory)) {
            files = paths.filter(path -> Files.isRegularFile(path) && path.toString().endsWith(".json")).sorted().toList();
        }
        if (files.isEmpty()) {
            return;
        }
        Map<JsonObject, Group> groups = new LinkedHashMap<>();
        List<Path> sources = new ArrayList<>(files.size());
        for (Path file : files) {
            JsonObject header = GsonHelper.readJsonFromFile(file).getAsJsonObject();
            boolean packed = index.itemGeometryFiles.contains(file);
            if (packed) {
                index.index(type.directory() + '/' + NAMESPACE + '/' + file.getFileName(), header);
            }
            JsonElement definitions = header.remove(type.key());
            if (definitions == null) {
                continue;
            }
            // 文件头整体参与分组，避免混合加载条件不同的定义
            Group group = groups.get(header);
            if (group == null) {
                group = new Group(type);
                groups.put(header, group);
            }
            if (definitions instanceof JsonArray array) {
                for (JsonElement definition : array) {
                    String identifier = definition.getAsJsonObject().getAsJsonObject("description").get("identifier").getAsString();
                    if (packed) {
                        group.reserve(identifier);
                    } else {
                        group.add(identifier, definition);
                    }
                    useScripts.index(type.key(), identifier, definition);
                }
            } else {
                for (Map.Entry<String, JsonElement> definition : definitions.getAsJsonObject().entrySet()) {
                    group.add(definition.getKey(), definition.getValue());
                    useScripts.index(type.key(), definition.getKey(), definition.getValue());
                }
            }
            if (!packed) {
                sources.add(file);
            }
        }
        Path temporary = deferred == null ? Files.createTempDirectory(directory, "bundles-") : null;
        List<Path> outputs = new ArrayList<>(groups.size());
        int sequence = 0;
        for (Map.Entry<JsonObject, Group> entry : groups.entrySet()) {
            Group group = entry.getValue();
            if (group.definitions instanceof JsonArray array ? array.isEmpty() : group.definitions.getAsJsonObject().isEmpty()) {
                continue;
            }
            JsonObject document = new JsonObject();
            entry.getKey().entrySet().forEach(header -> document.add(header.getKey(), header.getValue()));
            document.add(type.key(), group.definitions);
            String name = sequence++ + type.suffix();
            String relative = type.directory() + '/' + NAMESPACE + '/' + name;
            index.index(relative, document);
            if (deferred != null) {
                deferred.put(relative, document);
            } else {
                Path output = temporary.resolve(name);
                GsonHelper.writeJsonFile(document, output);
                outputs.add(output);
            }
        }
        // 先完成临时文件，再替换源文件；重新整理同一目录时也不会覆盖尚未读取的输入
        for (Path source : sources) {
            Files.delete(source);
        }
        Path destination = directory.resolve(NAMESPACE);
        if (!outputs.isEmpty()) {
            Files.createDirectories(destination);
            for (Path output : outputs) {
                Files.move(output, destination.resolve(output.getFileName().toString()));
            }
        }
        if (temporary != null) {
            Files.delete(temporary);
        }
    }

    private record DefinitionType(String directory, String key, String suffix) {
    }

    private static final class Group {
        private final DefinitionType type;
        private final Set<String> identifiers = new HashSet<>();
        private final JsonElement definitions;

        private Group(DefinitionType type) {
            this.type = type;
            this.definitions = type.key().equals("minecraft:geometry") ? new JsonArray() : new JsonObject();
        }

        private void reserve(String identifier) throws IOException {
            if (!this.identifiers.add(identifier)) {
                throw new IOException("Duplicate Bedrock " + this.type.key() + " identifier: " + identifier);
            }
        }

        private void add(String identifier, JsonElement definition) throws IOException {
            this.reserve(identifier);
            if (this.definitions instanceof JsonArray array) {
                array.add(definition);
            } else {
                this.definitions.getAsJsonObject().add(identifier, definition);
            }
        }
    }
}
