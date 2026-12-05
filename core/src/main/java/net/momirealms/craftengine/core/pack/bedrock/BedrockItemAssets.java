package net.momirealms.craftengine.core.pack.bedrock;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.momirealms.craftengine.core.pack.bedrock.item.visual.BedrockItemTextures;
import net.momirealms.craftengine.core.util.FileUtils;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.ResourcePackUtils;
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
    private final BedrockItemTextures textures;
    private final BedrockAttachableTemplates attachables;
    private final Definitions blocks;
    private final Definitions entities;
    private final Definitions animations;
    private final Definitions controllers;

    public BedrockItemAssets(Path root) {
        this(root, new HashSet<>());
    }

    BedrockItemAssets(Path root, Set<Path> geometryFiles) {
        this(root, geometryFiles, null);
    }

    BedrockItemAssets(Path root, BedrockDefinitionIndex index) {
        this(root, index.itemGeometryFiles, index.templates);
    }

    private BedrockItemAssets(Path root, Set<Path> geometryFiles, @Nullable BedrockAttachableTemplates attachables) {
        this.root = root;
        this.attachables = attachables;
        this.textures = new BedrockItemTextures(root);
        this.blocks = new Definitions(root.resolve("models/blocks/ce"), BedrockFormatVersions.GEOMETRY, "minecraft:geometry", ".geo.json", geometryFiles);
        this.entities = new Definitions(root.resolve("models/entity/ce"), BedrockFormatVersions.GEOMETRY, "minecraft:geometry", ".geo.json", geometryFiles);
        this.animations = new Definitions(root.resolve("animations/ce"), BedrockFormatVersions.ANIMATION, "animations", ".animation.json", null);
        this.controllers = new Definitions(root.resolve("render_controllers/ce"), BedrockFormatVersions.RENDER_CONTROLLER, "render_controllers", ".render_controllers.json", null);
    }

    public Path root() {
        return this.root;
    }

    public BedrockItemTextures textures() {
        return this.textures;
    }

    public void writeAttachable(Key id, JsonObject description) throws IOException {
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

    public void discardAttachable(Key id) throws IOException {
        if (this.attachables != null) {
            this.attachables.discard(id);
        } else {
            Files.deleteIfExists(this.root.resolve(BedrockAttachableTemplates.path(id)));
        }
    }

    public String writeEntityGeometry(JsonObject geometry) throws IOException {
        return this.entities.geometry(geometry);
    }

    public void entityGeometries(JsonArray geometries, JsonObject references) throws IOException {
        Map<String, String> aliases = new HashMap<>();
        for (JsonElement element : geometries) {
            JsonObject geometry = element.getAsJsonObject();
            String id = geometry.getAsJsonObject("description").get("identifier").getAsString();
            String shared = this.writeEntityGeometry(geometry);
            if (!shared.equals(id)) {
                aliases.put(id, shared);
            }
        }
        GsonHelper.replaceStringValues(references, aliases);
    }

    public void animations(JsonObject definitions, JsonObject references) throws IOException {
        Map<String, String> aliases = this.animations.named(definitions, true);
        GsonHelper.replaceStringValues(references, aliases);
    }

    public void controllers(JsonObject definitions, JsonArray references) throws IOException {
        Map<String, String> aliases = this.controllers.named(definitions, false);
        GsonHelper.replaceStrings(references, aliases, aliases);
    }

    private static final class Definitions {
        private static final byte[] COMMA = {','};
        private static final int TARGET_FILE_SIZE = 1024 * 1024;
        private final Path directory;
        private final String suffix;
        private final Set<Path> geometryFiles;
        private final byte[] header;
        private final byte[] footer;
        private final Map<Integer, List<Entry>> byHash = new HashMap<>();
        private final byte[] buffer = new byte[8192];
        private Path file;
        private long end;
        private int sequence;

        private Definitions(Path directory, String version, String key, String suffix, Set<Path> geometryFiles) {
            this.directory = directory;
            this.suffix = suffix;
            this.geometryFiles = geometryFiles;
            boolean geometry = key.equals("minecraft:geometry");
            this.header = ("{\"format_version\":\"" + version + "\",\"" + key + "\":" + (geometry ? "[" : "{")).getBytes(StandardCharsets.UTF_8);
            this.footer = (geometry ? "]}" : "}}").getBytes(StandardCharsets.UTF_8);
        }

        private String geometry(JsonObject geometry) throws IOException {
            JsonObject description = geometry.getAsJsonObject("description");
            String id = description.remove("identifier").getAsString();
            int hash = geometry.hashCode();
            List<Entry> entries = this.byHash.computeIfAbsent(hash, ignored -> new ArrayList<>(1));
            try {
                for (Entry entry : entries) {
                    description.addProperty("identifier", entry.id());
                    if (entry.matches(encode(geometry), this.buffer)) {
                        return entry.id();
                    }
                }
                description.addProperty("identifier", id);
                entries.add(this.append(id, encode(geometry), true));
                return id;
            } finally {
                description.addProperty("identifier", id);
            }
        }

        private Map<String, String> named(JsonObject definitions, boolean animation) throws IOException {
            if (definitions.isEmpty()) {
                return Map.of();
            }
            Map<String, String> aliases = new HashMap<>();
            Set<String> used = new HashSet<>();
            for (Map.Entry<String, JsonElement> definition : definitions.entrySet()) {
                String id = definition.getKey();
                byte[] body = encode(definition.getValue());
                if (animation && !BedrockAttachableSharing.isStaticPose(definition.getValue())) {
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
                if (this.geometryFiles != null) {
                    this.geometryFiles.add(next);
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
                    return new Entry(id, this.file, offset, body.length);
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

    private record Entry(String id, Path file, long offset, int length) {
        private boolean matches(byte[] bytes, byte[] buffer) throws IOException {
            return this.length == bytes.length && FileUtils.regionEquals(this.file, this.offset, bytes, buffer);
        }
    }
}

