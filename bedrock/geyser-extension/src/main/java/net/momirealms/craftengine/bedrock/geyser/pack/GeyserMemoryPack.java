package net.momirealms.craftengine.bedrock.geyser.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.momirealms.craftengine.bedrock.BedrockPackFiles;
import net.momirealms.craftengine.bedrock.BedrockPackMetadata;
import org.geysermc.geyser.api.pack.ResourcePack;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.UUID;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class GeyserMemoryPack {
    private static final JsonObject MANIFEST = JsonParser.parseString("""
            {"format_version":2,"header":{
            "version":[1,0,0],"min_engine_version":[1,21,0]},"modules":[{"type":"resources","version":[1,0,0]}]}
            """).getAsJsonObject();

    private GeyserMemoryPack() {
    }

    public static ResourcePack create(Map<String, byte[]> files, BedrockPackMetadata metadata) throws IOException {
        byte[] manifest = manifest(metadata, files).toString().getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(4096);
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
        if (name.endsWith(".png")) {
            CRC32 crc = new CRC32();
            crc.update(contents);
            entry.setMethod(ZipEntry.STORED);
            entry.setSize(contents.length);
            entry.setCrc(crc.getValue());
        }
        zip.putNextEntry(entry);
        zip.write(contents);
        zip.closeEntry();
    }

    private static JsonObject manifest(BedrockPackMetadata metadata, Map<String, byte[]> files) {
        JsonObject manifest = MANIFEST.deepCopy();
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
