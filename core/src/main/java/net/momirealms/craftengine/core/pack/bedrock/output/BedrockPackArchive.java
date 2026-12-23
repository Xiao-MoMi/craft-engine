package net.momirealms.craftengine.core.pack.bedrock.output;

import com.google.common.collect.Iterators;
import com.google.common.collect.PeekingIterator;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.bedrock.BedrockPackFiles;
import net.momirealms.craftengine.core.pack.bedrock.BedrockFormatVersions;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.ZipUtils;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.util.*;
import java.util.stream.Stream;
import java.util.zip.*;

import static net.momirealms.craftengine.bedrock.BedrockPackLayout.FORMAT_VERSION;

final class BedrockPackArchive {
    private static final String MANIFEST = "manifest.json";
    private static final int ITEM_GEOMETRY_COMPRESSION_LEVEL = 8;

    private BedrockPackArchive() {
    }

    static void write(
            Path pack,
            Path data,
            Path dataDestination,
            boolean protection,
            String name,
            String description,
            BedrockAttachableTemplates templates
    ) throws IOException {
        JsonObject manifest = manifest(name, description);
        SortedMap<String, Path> files = new TreeMap<>();
        try (Stream<Path> paths = Files.walk(pack)) {
            paths.filter(Files::isRegularFile).forEach(path -> files.put(pack.relativize(path).toString().replace('\\', '/'), path));
        }
        files.remove(MANIFEST);
        String fingerprint = protection ? null : contentFingerprint(files, manifest, templates);
        Path dataDirectory = Files.createDirectories(dataDestination.getParent());
        Path temporaryData = Files.createTempFile(dataDirectory, "bedrock-data-", ".tmp");
        try {
            if (protection) {
                Files.deleteIfExists(data.resolve(BedrockPackFiles.CONTENT_SHA256));
            } else {
                Files.writeString(data.resolve(BedrockPackFiles.CONTENT_SHA256), fingerprint);
            }
            if (protection || !reuseClientPack(data, dataDestination, temporaryData, fingerprint)) {
                UUID header = protection ? UUID.randomUUID() : UUID.nameUUIDFromBytes(("header/" + fingerprint).getBytes(StandardCharsets.US_ASCII));
                UUID module = protection ? UUID.randomUUID() : UUID.nameUUIDFromBytes(("module/" + fingerprint).getBytes(StandardCharsets.US_ASCII));
                manifest.getAsJsonObject("header").addProperty("uuid", header.toString());
                manifest.getAsJsonArray("modules").get(0).getAsJsonObject().addProperty("uuid", module.toString());
                Path path = pack.resolve(MANIFEST);
                GsonHelper.writeJsonFile(manifest, path);
                files.put(MANIFEST, path);
                writeClientPack(files, data, temporaryData, templates);
            }
            Files.move(temporaryData, dataDestination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporaryData);
        }
    }

    private static String contentFingerprint(SortedMap<String, Path> files, JsonObject manifest, BedrockAttachableTemplates templates) throws IOException {
        MessageDigest digest = BedrockPackFiles.sha256();
        try (DataOutputStream output = new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(), digest))) {
            byte[] metadata = manifest.toString().getBytes(StandardCharsets.UTF_8);
            output.writeInt(metadata.length);
            output.write(metadata);
            forEachEntry(files, templates, (name, size, content) -> {
                output.writeUTF(name);
                output.writeLong(size);
                content.write(output);
            });
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static void forEachEntry(SortedMap<String, Path> files, BedrockAttachableTemplates templates, PackEntry consumer) throws IOException {
        // 指纹和压缩共用排序后的目录，分别按完整路径合并模板，遇到同名文件时以实体文件为准。
        PeekingIterator<Map.Entry<String, Path>> paths = Iterators.peekingIterator(files.entrySet().iterator());
        templates.forEach((name, entry) -> {
            while (paths.hasNext() && paths.peek().getKey().compareTo(name) < 0) {
                emitFile(paths.next(), consumer);
            }
            if (paths.hasNext() && paths.peek().getKey().equals(name)) {
                emitFile(paths.next(), consumer);
            } else {
                consumer.accept(name, entry.size(), entry::write);
            }
        });
        while (paths.hasNext()) {
            emitFile(paths.next(), consumer);
        }
    }

    private static void emitFile(Map.Entry<String, Path> file, PackEntry consumer) throws IOException {
        consumer.accept(file.getKey(), Files.size(file.getValue()), output -> Files.copy(file.getValue(), output));
    }

    @FunctionalInterface
    private interface PackEntry {
        void accept(String name, long size, Content content) throws IOException;
    }

    @FunctionalInterface
    private interface Content {
        void write(OutputStream output) throws IOException;
    }

    private static boolean reuseClientPack(Path data, Path previous, Path output, String fingerprint) {
        if (!Files.isRegularFile(previous)) {
            return false;
        }
        try (ZipFile archive = new ZipFile(previous.toFile())) {
            ZipEntry client = archive.getEntry(BedrockPackFiles.CLIENT_PACK);
            if (client == null || archive.getEntry(BedrockPackFiles.CONTENT_SHA256) == null || !fingerprint.equals(BedrockPackFiles.readDigest(archive, BedrockPackFiles.CONTENT_SHA256))) {
                return false;
            }
            String expected = BedrockPackFiles.readDigest(archive, BedrockPackFiles.CLIENT_SHA256);
            Files.writeString(data.resolve(BedrockPackFiles.CLIENT_SHA256), expected);
            MessageDigest digest = BedrockPackFiles.sha256();
            try (InputStream input = new DigestInputStream(archive.getInputStream(client), digest)) {
                ZipUtils.compressWithStoredEntry(
                        data,
                        output,
                        BedrockPackFiles.CLIENT_PACK,
                        input,
                        client.getSize(),
                        client.getCrc()
                );
            }
            return expected.equals(HexFormat.of().formatHex(digest.digest()));
        } catch (IOException exception) {
            return false;
        }
    }

    private static void writeClientPack(SortedMap<String, Path> files, Path data, Path output, BedrockAttachableTemplates templates) throws IOException {
        Path temporary = Files.createTempFile(output.getParent(), "bedrock-pack-", ".tmp");
        try {
            CRC32 crc = new CRC32();
            MessageDigest digest = BedrockPackFiles.sha256();
            try (OutputStream client = new CheckedOutputStream(new DigestOutputStream(Files.newOutputStream(temporary), digest), crc);
                 ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(client, 64 * 1024))) {
                forEachEntry(files, templates, (name, size, content) -> {
                    ZipEntry entry = new ZipEntry(name);
                    entry.setTime(0L);
                    boolean itemGeometry = name.startsWith("models/entity/ce/item_definitions_") && name.endsWith(".geo.json");
                    zip.setLevel(itemGeometry ? ITEM_GEOMETRY_COMPRESSION_LEVEL : Deflater.DEFAULT_COMPRESSION);
                    zip.putNextEntry(entry);
                    content.write(zip);
                    zip.closeEntry();
                });
            }
            Files.writeString(data.resolve(BedrockPackFiles.CLIENT_SHA256), HexFormat.of().formatHex(digest.digest()));
            try (InputStream input = Files.newInputStream(temporary)) {
                ZipUtils.compressWithStoredEntry(
                        data,
                        output,
                        BedrockPackFiles.CLIENT_PACK,
                        input,
                        Files.size(temporary),
                        crc.getValue()
                );
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static JsonObject manifest(String name, String description) {
        JsonArray version = new JsonArray();
        version.add(1);
        version.add(0);
        version.add(0);

        JsonArray engineVersion = new JsonArray();
        engineVersion.add(1);
        engineVersion.add(21);
        engineVersion.add(0);

        JsonObject header = new JsonObject();
        header.addProperty("name", name);
        header.addProperty("description", description);
        header.add("version", version);
        header.add("min_engine_version", engineVersion);

        JsonObject module = new JsonObject();
        module.addProperty("type", "resources");
        module.add("version", version);

        JsonArray modules = new JsonArray();
        modules.add(module);

        JsonObject manifest = new JsonObject();
        manifest.addProperty(FORMAT_VERSION, BedrockFormatVersions.MANIFEST);
        manifest.add("header", header);
        manifest.add("modules", modules);
        return manifest;
    }
}
