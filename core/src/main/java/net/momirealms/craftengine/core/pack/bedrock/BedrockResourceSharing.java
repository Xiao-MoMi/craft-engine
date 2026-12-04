package net.momirealms.craftengine.core.pack.bedrock;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.momirealms.craftengine.bedrock.BedrockPackLayout;
import net.momirealms.craftengine.bedrock.RegistrationPlanKind;
import net.momirealms.craftengine.core.util.FileUtils;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.HashUtils;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.ToIntFunction;
import java.util.stream.Stream;

public final class BedrockResourceSharing {
    private static final ToIntFunction<String> NUMBER_HASH = value -> Double.hashCode(Double.parseDouble(value));

    private BedrockResourceSharing() {
    }

    public static void share(Path root) throws IOException {
        share(root, root.resolve(RegistrationPlanKind.BLOCK.file()), null);
    }

    static void share(Path root, Path blockPlan, @Nullable BedrockDefinitionIndex index) throws IOException {
        // 展示方块可能在后续场景中补充姿态，必须等所有资源定稿后再共享；缓存只存活于本次生成。
        Set<String> animatedTiles = new HashSet<>();
        List<References> references = readReferences(root, blockPlan, animatedTiles);
        Set<String> textures = new HashSet<>();
        Set<String> geometries = new HashSet<>();
        for (References reference : references) {
            reference.textures().forEach(value -> collectStrings(value.value(), textures));
            reference.geometries().forEach(value -> collectStrings(value.value(), geometries));
        }
        if (index != null) {
            index.templates.collectResources(textures, geometries);
        }
        List<Path> redundantFiles = new ArrayList<>();
        Map<String, String> textureAliases = shareTextures(root, textures, animatedTiles, redundantFiles);
        Map<String, String> geometryAliases = shareGeometries(root, geometries, redundantFiles);
        if (index != null) {
            index.templates.resourceAliases(textureAliases, geometryAliases);
        }
        for (References reference : references) {
            boolean changed = false;
            for (Reference value : reference.textures()) {
                changed |= value.replace(textureAliases);
            }
            for (Reference value : reference.geometries()) {
                changed |= value.replace(geometryAliases);
            }
            if (reference.path().equals(root.resolve("entity/item_display.entity.json"))) {
                changed |= BedrockDisplaySharing.share(root, reference.document().getAsJsonObject());
            }
            if (index != null && reference.path().startsWith(root.resolve("attachables"))) {
                String name = root.relativize(reference.path()).toString().replace('\\', '/');
                index.attachables.put(name, reference.document().getAsJsonObject());
                if (changed) {
                    index.dirtyAttachables.add(name);
                }
            } else if (changed) {
                GsonHelper.writeJsonFile(reference.document(), reference.path());
            }
        }
        for (Path file : redundantFiles) {
            Files.delete(file);
        }
    }

    private static Map<String, String> shareTextures(Path root, Set<String> references, Set<String> animatedTiles, List<Path> redundantFiles) throws IOException {
        Map<String, String> pathsByHash = new HashMap<>();
        Map<String, String> aliases = new HashMap<>();
        Path nativeTextures = root.resolve(BedrockPackLayout.NATIVE_MODEL_TEXTURES);
        byte[] buffer = new byte[16 * 1024];
        for (Path file : files(root.resolve(BedrockPackLayout.CRAFTENGINE_TEXTURES), ".png")) {
            if (file.startsWith(nativeTextures)) {
                continue;
            }
            String path = root.relativize(file).toString().replace('\\', '/');
            String texture = path.substring(0, path.length() - 4);
            if (!references.contains(texture) && !references.contains(path)) {
                continue;
            }
            // flipbook 会更新地形图集槽位；首帧相同不代表整段动画相同，保留这些槽位的独立路径。
            if (animatedTiles.contains(texture) || animatedTiles.contains(path)) {
                continue;
            }
            String shared = pathsByHash.putIfAbsent(HashUtils.sha1(file, buffer), path);
            // 哈希只用于索引；逐字节确认相同，保留 PNG 元数据及透明像素的原始语义。
            if (shared != null && FileUtils.contentEquals(root.resolve(shared), file, buffer)) {
                aliases.put(path, shared);
                aliases.put(texture, shared.substring(0, shared.length() - 4));
                redundantFiles.add(file);
            }
        }
        return aliases;
    }

    private static Map<String, String> shareGeometries(Path root, Set<String> references, List<Path> redundantFiles) throws IOException {
        Map<Integer, List<GeometryRef>> geometries = new HashMap<>();
        Object2IntOpenHashMap<String> numberHashes = new Object2IntOpenHashMap<>();
        Map<String, String> aliases = new HashMap<>();
        for (Path file : files(root.resolve("models"), ".geo.json")) {
            JsonObject document = GsonHelper.readJsonFromFile(file).getAsJsonObject();
            JsonArray definitions = document.getAsJsonArray("minecraft:geometry");
            if (definitions == null) {
                continue;
            }
            JsonObject header = geometryHeader(document);
            int headerHash = 31 * header.hashCode();
            boolean changed = false;
            for (Iterator<JsonElement> iterator = definitions.iterator(); iterator.hasNext();) {
                JsonObject geometry = iterator.next().getAsJsonObject();
                JsonObject description = geometry.getAsJsonObject("description");
                String id = description.get("identifier").getAsString();
                if (!references.contains(id) || !(id.startsWith(BedrockPackLayout.GEOMETRY_PREFIX) || id.startsWith("geometry.item_display."))) {
                    continue;
                }
                // 仅忽略标识符；格式版本、骨骼名、UV、材质槽和所有显示变换都参与比较。
                // 其余子节点已定稿，可共享只读引用，无需深拷贝整个网格。
                JsonObject shape = geometryShape(geometry);
                int hash = headerHash + geometryHash(shape, numberHashes);
                List<GeometryRef> candidates = geometries.computeIfAbsent(hash, ignored -> new ArrayList<>(1));
                String previous = null;
                for (GeometryRef candidate : candidates) {
                    if (candidate.matches(file, document, header, shape)) {
                        previous = candidate.id();
                        break;
                    }
                }
                if (previous == null) {
                    candidates.add(new GeometryRef(file, id));
                } else {
                    aliases.put(id, previous);
                    iterator.remove();
                    changed = true;
                }
            }
            if (changed && definitions.isEmpty()) {
                redundantFiles.add(file);
            } else if (changed) {
                GsonHelper.writeJsonFile(document, file);
            }
        }
        return aliases;
    }

    private static JsonObject geometryHeader(JsonObject document) {
        JsonObject header = new JsonObject();
        header.asMap().putAll(document.asMap());
        header.remove("minecraft:geometry");
        return header;
    }

    private static JsonObject geometryShape(JsonObject geometry) {
        JsonObject shape = new JsonObject();
        shape.asMap().putAll(geometry.asMap());
        JsonObject description = new JsonObject();
        description.asMap().putAll(geometry.getAsJsonObject("description").asMap());
        description.remove("identifier");
        shape.add("description", description);
        return shape;
    }

    private static int geometryHash(JsonElement element, Object2IntOpenHashMap<String> numberHashes) {
        if (element instanceof JsonObject object) {
            int hash = 0;
            for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
                hash += entry.getKey().hashCode() ^ geometryHash(entry.getValue(), numberHashes);
            }
            return hash;
        }
        if (element instanceof JsonArray array) {
            int hash = 1;
            for (int i = 0, size = array.size(); i < size; i++) {
                hash = 31 * hash + geometryHash(array.get(i), numberHashes);
            }
            return hash;
        }
        // 几何由 Gson 从文件解析，数字的哈希取决于 double 值，重复出现的数值只转换一次
        if (element instanceof JsonPrimitive primitive && primitive.isNumber()) {
            return numberHashes.computeIfAbsent(primitive.getAsString(), NUMBER_HASH);
        }
        return element.hashCode();
    }

    private static List<References> readReferences(Path root, Path blockPlan, Set<String> animatedTiles) throws IOException {
        List<References> result = new ArrayList<>();
        for (String directory : List.of("attachables", "entity")) {
            String type = directory.equals("attachables") ? "minecraft:attachable" : "minecraft:client_entity";
            for (Path file : files(root.resolve(directory), ".json")) {
                JsonObject document = GsonHelper.readJsonFromFile(file).getAsJsonObject();
                JsonObject description = document.getAsJsonObject(type).getAsJsonObject("description");
                References reference = new References(file, document, new ArrayList<>(), new ArrayList<>());
                if (description.has("textures")) {
                    reference.textures().add(new Reference(description, "textures"));
                }
                if (description.has("geometry")) {
                    reference.geometries().add(new Reference(description, "geometry"));
                }
                result.add(reference);
            }
        }
        JsonObject terrain = null;
        for (String atlas : List.of(BedrockPackLayout.ITEM_TEXTURE_ATLAS, BedrockPackLayout.TERRAIN_TEXTURE_ATLAS)) {
            Path file = root.resolve(atlas);
            if (Files.exists(file)) {
                JsonObject document = GsonHelper.readJsonFromFile(file).getAsJsonObject();
                if (atlas.equals(BedrockPackLayout.TERRAIN_TEXTURE_ATLAS)) {
                    terrain = document.getAsJsonObject("texture_data");
                }
                List<Reference> textures = new ArrayList<>();
                document.getAsJsonObject("texture_data").entrySet().forEach(entry -> textures.add(new Reference(entry.getValue().getAsJsonObject(), "textures")));
                result.add(new References(file, document, textures, List.of()));
            }
        }
        Path flipbooks = root.resolve(BedrockPackLayout.FLIPBOOK_TEXTURES);
        if (Files.exists(flipbooks)) {
            JsonArray document = GsonHelper.readJsonFromFile(flipbooks).getAsJsonArray();
            List<Reference> textures = new ArrayList<>(document.size());
            for (JsonElement element : document) {
                // 只替换贴图路径，atlas_tile、帧顺序、时长和插值开关均保持原值。
                JsonObject flipbook = element.getAsJsonObject();
                textures.add(new Reference(flipbook, "flipbook_texture"));
                String tile = flipbook.get("atlas_tile").getAsString();
                if (terrain != null && terrain.has(tile)) {
                    collectStrings(terrain.getAsJsonObject(tile).get("textures"), animatedTiles);
                }
            }
            result.add(new References(flipbooks, document, textures, List.of()));
        }
        if (Files.exists(blockPlan)) {
            JsonObject document = GsonHelper.readJsonFromFile(blockPlan).getAsJsonObject();
            List<Reference> geometries = new ArrayList<>();
            document.getAsJsonArray(BedrockPackLayout.ENTRIES).forEach(entry -> geometries.add(new Reference(entry.getAsJsonObject(), BedrockPackLayout.GEOMETRY)));
            JsonArray overrides = document.getAsJsonArray(BedrockPackLayout.VANILLA_OVERRIDES);
            if (overrides != null) {
                overrides.forEach(entry -> geometries.add(new Reference(entry.getAsJsonObject(), BedrockPackLayout.GEOMETRY)));
            }
            result.add(new References(blockPlan, document, List.of(), geometries));
        }
        return result;
    }

    private static List<Path> files(Path directory, String suffix) throws IOException {
        if (!Files.exists(directory)) {
            return List.of();
        }
        try (Stream<Path> files = Files.walk(directory)) {
            return files.filter(file -> Files.isRegularFile(file) && file.toString().endsWith(suffix)).sorted().toList();
        }
    }

    static void collectStrings(JsonElement value, Set<String> result) {
        if (value instanceof JsonObject object) {
            object.entrySet().forEach(entry -> collectStrings(entry.getValue(), result));
        } else if (value instanceof JsonArray array) {
            array.forEach(element -> collectStrings(element, result));
        } else if (value instanceof JsonPrimitive primitive && primitive.isString()) {
            result.add(primitive.getAsString());
        }
    }

    private record References(Path path, JsonElement document, List<Reference> textures, List<Reference> geometries) {
    }

    private record Reference(JsonObject object, String key) {
        private JsonElement value() {
            return this.object.get(this.key);
        }

        private boolean replace(Map<String, String> aliases) {
            return GsonHelper.replaceStringValues(this.object, this.key, aliases);
        }
    }

    private record GeometryRef(Path file, String id) {
        boolean matches(Path currentFile, JsonObject currentDocument, JsonObject header, JsonObject shape) throws IOException {
            JsonObject stored = this.file.equals(currentFile) ? currentDocument : GsonHelper.readJsonFromFile(this.file).getAsJsonObject();
            if (!this.file.equals(currentFile) && !header.equals(geometryHeader(stored))) {
                return false;
            }
            for (JsonElement entry : stored.getAsJsonArray("minecraft:geometry")) {
                JsonObject other = entry.getAsJsonObject();
                if (this.id.equals(other.getAsJsonObject("description").get("identifier").getAsString()) && shape.equals(geometryShape(other))) {
                    return true;
                }
            }
            return false;
        }
    }
}
