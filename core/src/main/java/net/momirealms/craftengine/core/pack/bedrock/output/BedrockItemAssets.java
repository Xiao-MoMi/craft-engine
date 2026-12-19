package net.momirealms.craftengine.core.pack.bedrock.output;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.momirealms.craftengine.core.pack.bedrock.BedrockFormatVersions;
import net.momirealms.craftengine.core.pack.bedrock.BedrockResourceIds;
import net.momirealms.craftengine.core.pack.bedrock.texture.BedrockItemTextures;
import net.momirealms.craftengine.core.util.*;
import org.apache.commons.io.function.IORunnable;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.*;

public final class BedrockItemAssets {
    private final Path root;
    private final BedrockResourceIds identifiers;
    private final BedrockItemTextures textures;
    private final BedrockAttachableTemplates attachables;
    private final Definitions blocks;
    private final Definitions entities;
    private final JsonContentIndex<Entry> entityGeometryIndex = new JsonContentIndex<>(Entry::geometryKey);
    private final Definitions animations;
    private final Definitions controllers;
    private final List<IORunnable> pending = new ArrayList<>();
    private boolean collecting;

    public BedrockItemAssets(Path root) {
        this(root, null, new BedrockResourceIds());
    }

    public BedrockItemAssets(Path root, BedrockResourceIds identifiers) {
        this(root, null, identifiers);
    }

    BedrockItemAssets(Path root, @Nullable BedrockDefinitionIndex index) {
        this(root, index, new BedrockResourceIds());
    }

    private BedrockItemAssets(Path root, @Nullable BedrockDefinitionIndex index, BedrockResourceIds identifiers) {
        this.root = root;
        this.identifiers = identifiers;
        this.attachables = index == null ? null : index.templates;
        this.textures = new BedrockItemTextures(root);
        this.blocks = new Definitions(root.resolve("models/blocks/ce"), BedrockFormatVersions.GEOMETRY, "minecraft:geometry", ".geo.json", index);
        this.entities = new Definitions(root.resolve("models/entity/ce"), BedrockFormatVersions.GEOMETRY, "minecraft:geometry", ".geo.json", index);
        this.animations = new Definitions(root.resolve("animations/ce"), BedrockFormatVersions.ANIMATION, "animations", ".animation.json", null);
        this.controllers = new Definitions(root.resolve("render_controllers/ce"), BedrockFormatVersions.RENDER_CONTROLLER, "render_controllers", ".render_controllers.json", null);
    }

    public Path root() {
        return this.root;
    }

    public BedrockResourceIds identifiers() {
        return this.identifiers;
    }

    public BedrockItemTextures textures() {
        return this.textures;
    }

    public void beginItem() {
        this.collecting = true;
    }

    public void commitItem() throws IOException {
        // 分片和内容索引只追加。按构建顺序先解析共享定义的别名，再写入引用它们的模板。
        this.collecting = false;
        for (IORunnable write : this.pending) {
            write.run();
        }
        this.pending.clear();
    }

    public void discardItem() {
        this.pending.clear();
        this.collecting = false;
    }

    public void writeAttachable(Key id, JsonObject description) throws IOException {
        if (this.collecting) {
            this.pending.add(() -> this.writeAttachable(id, description));
            return;
        }
        // 同一份描述可用于手持和头槽，写出时再设置各自的 ID。
        description.addProperty("identifier", id.asString());
        if (this.attachables != null) {
            this.attachables.put(id, description);
        } else {
            ResourcePackUtils.writeBedrockJson(
                    BedrockFormatVersions.ATTACHABLE,
                    "minecraft:attachable",
                    GsonHelper.createObject("description", description),
                    this.root.resolve(BedrockAttachableTemplates.path(id))
            );
        }
    }

    public void writeBlockGeometry(String identifier, JsonObject geometry) throws IOException {
        this.blocks.append(identifier, Definitions.encode(geometry), true);
    }

    public String writeEntityGeometry(JsonObject geometry) throws IOException {
        return this.writeEntityGeometry(null, geometry);
    }

    private String writeEntityGeometry(@Nullable Key source, JsonObject geometry) throws IOException {
        JsonObject description = geometry.getAsJsonObject("description");
        // 保留已有几何文件的字段顺序；比较时只忽略顶层 description 中的 identifier。
        String id = description.remove("identifier").getAsString();
        description.addProperty("identifier", id);
        JsonObject shape = BedrockResourceSharing.geometryShape(geometry);
        return this.entityGeometryIndex.intern(shape, () -> {
            if (source != null) {
                this.identifiers.claimDefinition(id, source);
            }
            return this.entities.append(id, Definitions.encode(geometry), true);
        }).id();
    }

    public void entityGeometries(Key source, JsonArray geometries, JsonObject references) throws IOException {
        if (this.collecting) {
            this.pending.add(() -> this.entityGeometries(source, geometries, references));
            return;
        }
        Map<String, String> aliases = new HashMap<>();
        for (JsonElement element : geometries) {
            JsonObject geometry = element.getAsJsonObject();
            String id = geometry.getAsJsonObject("description").get("identifier").getAsString();
            String shared = this.writeEntityGeometry(source, geometry);
            if (!shared.equals(id)) {
                aliases.put(id, shared);
            }
        }
        GsonHelper.replaceStringValues(references, aliases);
    }

    public void animations(Key source, JsonObject definitions, JsonObject references) throws IOException {
        if (this.collecting) {
            this.pending.add(() -> this.animations(source, definitions, references));
            return;
        }
        Map<String, String> aliases = this.animations.named(source, definitions, true);
        GsonHelper.replaceStringValues(references, aliases);
    }

    public void controllers(Key source, JsonObject definitions, JsonArray references) throws IOException {
        if (this.collecting) {
            this.pending.add(() -> this.controllers(source, definitions, references));
            return;
        }
        Map<String, String> aliases = this.controllers.named(source, definitions, false);
        GsonHelper.replaceStrings(references, aliases, aliases);
    }

    private final class Definitions {
        private static final byte[] COMMA = {','};
        private static final int TARGET_FILE_SIZE = 1024 * 1024;
        private final Path directory;
        private final String suffix;
        private final BedrockDefinitionIndex geometryIndex;
        private final byte[] header;
        private final byte[] footer;
        private final Map<Integer, List<Entry>> byHash = new HashMap<>();
        private final byte[] buffer = new byte[8192];
        private Path file;
        private long end;
        private int sequence;

        private Definitions(Path directory, String version, String key, String suffix, @Nullable BedrockDefinitionIndex geometryIndex) {
            this.directory = directory;
            this.suffix = suffix;
            this.geometryIndex = geometryIndex;
            boolean geometry = key.equals("minecraft:geometry");
            this.header = ("{\"format_version\":\"" + version + "\",\"" + key + "\":" + (geometry ? "[" : "{")).getBytes(StandardCharsets.UTF_8);
            this.footer = (geometry ? "]}" : "}}").getBytes(StandardCharsets.UTF_8);
        }

        private Map<String, String> named(Key source, JsonObject definitions, boolean animation) throws IOException {
            if (definitions.isEmpty()) {
                return Map.of();
            }
            Map<String, String> aliases = new HashMap<>();
            Set<String> used = new HashSet<>();
            for (Map.Entry<String, JsonElement> definition : definitions.entrySet()) {
                String id = definition.getKey();
                byte[] body = encode(definition.getValue());
                if (animation && !BedrockAttachableSharing.isStaticPose(definition.getValue())) {
                    BedrockItemAssets.this.identifiers.claimDefinition(id, source);
                    this.append(id, body, false);
                    continue;
                }
                // 同一 attachable 中的两个局部动画或控制器可能同时激活，必须保留两个实例。
                List<Entry> entries = this.byHash.computeIfAbsent(Arrays.hashCode(body), ignored -> new ArrayList<>(1));
                String shared = null;
                for (Entry entry : entries) {
                    if (!used.contains(entry.id()) && entry.matches(body, this.buffer)) {
                        shared = entry.id();
                        break;
                    }
                }
                if (shared == null) {
                    BedrockItemAssets.this.identifiers.claimDefinition(id, source);
                    entries.add(this.append(id, body, false));
                    used.add(id);
                } else {
                    aliases.put(id, shared);
                    used.add(shared);
                }
            }
            return aliases;
        }

        private static byte[] encode(JsonElement value) {
            return GsonHelper.toString(value).getBytes(StandardCharsets.UTF_8);
        }

        private Entry append(String id, byte[] body, boolean geometry) throws IOException {
            byte[] key = geometry ? null : (new JsonPrimitive(id).toString() + ':').getBytes(StandardCharsets.UTF_8);
            if (this.file == null || this.end + body.length > TARGET_FILE_SIZE) {
                Files.createDirectories(this.directory);
                Path next;
                do {
                    next = this.directory.resolve("item_definitions_" + this.sequence++ + this.suffix);
                } while (Files.exists(next));
                Files.createFile(next);
                try (SeekableByteChannel channel = Files.newByteChannel(next, StandardOpenOption.WRITE)) {
                    write(channel, this.header);
                    write(channel, this.footer);
                } catch (IOException e) {
                    Files.deleteIfExists(next);
                    throw e;
                }
                this.file = next;
                this.end = this.header.length;
            }
            // 索引只存定义所在的字节区间。每次追加后补回文件尾，可直接由现有打包和保护流程读取。
            try (SeekableByteChannel channel = Files.newByteChannel(this.file, StandardOpenOption.WRITE)) {
                channel.position(this.end);
                try {
                    if (this.end != this.header.length) {
                        write(channel, COMMA);
                    }
                    if (key != null) {
                        write(channel, key);
                    }
                    long offset = channel.position();
                    write(channel, body);
                    long end = channel.position();
                    write(channel, this.footer);
                    this.end = end;
                    Entry entry = new Entry(id, this.file, offset, body.length);
                    if (this.geometryIndex != null) {
                        this.geometryIndex.geometryEntries.computeIfAbsent(this.file, ignored -> new ArrayList<>()).add(entry);
                    }
                    return entry;
                } catch (IOException e) {
                    channel.truncate(this.end + this.footer.length);
                    channel.position(this.end);
                    write(channel, this.footer);
                    throw e;
                }
            }
        }

        private static void write(SeekableByteChannel channel, byte[] bytes) throws IOException {
            ByteBuffer buffer = ByteBuffer.wrap(bytes);
            while (buffer.hasRemaining()) {
                channel.write(buffer);
            }
        }
    }

    record Entry(String id, Path file, long offset, int length) {
        JsonObject geometryKey() throws IOException {
            try (SeekableByteChannel channel = Files.newByteChannel(this.file)) {
                byte[] bytes = FileUtils.readRegion(channel, this.offset, this.length);
                JsonObject geometry = GsonHelper.parseJson(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
                geometry.getAsJsonObject("description").remove("identifier");
                return geometry;
            }
        }

        private boolean matches(byte[] bytes, byte[] buffer) throws IOException {
            return this.length == bytes.length && FileUtils.regionEquals(this.file, this.offset, bytes, buffer);
        }
    }
}

