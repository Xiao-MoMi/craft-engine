package net.momirealms.craftengine.bedrock;

import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;

import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Pattern;

public final class PlayerHeadList {
    public static final String FILE_NAME = "player_heads.json";
    private static final Pattern SKIN_HASH = Pattern.compile("[0-9a-f]{32,64}");

    private PlayerHeadList() {
    }

    public static boolean isValidHash(String hash) {
        return SKIN_HASH.matcher(hash).matches();
    }

    public static List<String> read(Path file) throws IOException {
        try (JsonReader reader = new JsonReader(Files.newBufferedReader(file))) {
            reader.setStrictness(Strictness.STRICT);
            if (reader.peek() != JsonToken.BEGIN_ARRAY) {
                throw new IOException("Expected an array of player head hashes");
            }
            List<String> hashes = new ArrayList<>();
            reader.beginArray();
            while (reader.hasNext()) {
                if (reader.peek() != JsonToken.STRING) {
                    reader.skipValue();
                    continue;
                }
                String hash = reader.nextString();
                if (isValidHash(hash)) {
                    hashes.add(hash);
                }
            }
            reader.endArray();
            if (reader.peek() != JsonToken.END_DOCUMENT) {
                throw new IOException("Unexpected trailing player head data");
            }
            return hashes;
        } catch (NoSuchFileException missing) {
            return List.of();
        }
    }

    public static void write(Path file, List<String> hashes) throws IOException {
        AtomicFile.write(file, output -> {
            try (JsonWriter writer = new JsonWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8))) {
                writer.beginArray();
                for (String hash : new LinkedHashSet<>(hashes)) {
                    writer.value(hash);
                }
                writer.endArray();
            }
        });
    }
}
