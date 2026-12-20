package net.momirealms.craftengine.bedrock;

import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;
import com.google.gson.stream.MalformedJsonException;

import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;

public record PlayerHeadList(List<String> hashes, Map<String, String> names, Map<UUID, String> uuids, Map<String, Set<String>> models) {
    public static final String FILE_NAME = "player_heads.json";
    public static final PlayerHeadList EMPTY = new PlayerHeadList(List.of(), Map.of(), Map.of(), Map.of());

    public boolean isEmpty() {
        return this.hashes.isEmpty() && this.names.isEmpty() && this.uuids.isEmpty() && this.models.isEmpty();
    }

    public static boolean isValidHash(String hash) {
        if (hash.length() < 32 || hash.length() > 64) {
            return false;
        }
        for (int i = 0; i < hash.length(); i++) {
            char c = hash.charAt(i);
            if ((c < '0' || c > '9') && (c < 'a' || c > 'f')) {
                return false;
            }
        }
        return true;
    }

    public static UUID parseUuid(String value) {
        if (value.length() != 36) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    public static PlayerHeadList read(Path file) throws IOException {
        try (JsonReader reader = new JsonReader(Files.newBufferedReader(file))) {
            reader.setStrictness(Strictness.STRICT);
            if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                throw new MalformedJsonException("Expected a player head list");
            }
            List<String> hashes = null;
            Map<String, String> names = new HashMap<>();
            Map<UUID, String> uuids = new HashMap<>();
            Map<String, Set<String>> models = new HashMap<>();
            reader.beginObject();
            while (reader.hasNext()) {
                switch (reader.nextName()) {
                    case "heads" -> {
                        hashes = new ArrayList<>();
                        readGroup(reader, hashes, names, uuids, models);
                    }
                    case "fixed" -> readGroup(reader, null, names, uuids, models);
                    default -> reader.skipValue();
                }
            }
            reader.endObject();
            if (hashes == null) {
                throw new MalformedJsonException("Missing player head group 'heads'");
            }
            if (reader.peek() != JsonToken.END_DOCUMENT) {
                throw new MalformedJsonException("Unexpected trailing player head data");
            }
            return new PlayerHeadList(hashes, names, uuids, models);
        } catch (NoSuchFileException missing) {
            return EMPTY;
        }
    }

    private static void readGroup(JsonReader reader, List<String> hashes, Map<String, String> names, Map<UUID, String> uuids, Map<String, Set<String>> models) throws IOException {
        if (reader.peek() != JsonToken.BEGIN_OBJECT) {
            throw new MalformedJsonException("Expected a player head group");
        }
        reader.beginObject();
        while (reader.hasNext()) {
            String hash = reader.nextName();
            if (!isValidHash(hash) || reader.peek() != JsonToken.BEGIN_OBJECT) {
                reader.skipValue();
                continue;
            }
            if (hashes != null) {
                hashes.add(hash);
            }
            reader.beginObject();
            while (reader.hasNext()) {
                switch (reader.nextName()) {
                    case "names" -> readValues(reader, name -> names.put(name.toLowerCase(Locale.ROOT), hash));
                    case "uuids" -> readValues(reader, value -> {
                        UUID id = parseUuid(value);
                        if (id != null) {
                            uuids.put(id, hash);
                        }
                    });
                    case "models" -> {
                        Set<String> ids = new HashSet<>();
                        readValues(reader, ids::add);
                        if (!ids.isEmpty()) {
                            models.put(hash, Set.copyOf(ids));
                        }
                    }
                    default -> reader.skipValue();
                }
            }
            reader.endObject();
        }
        reader.endObject();
    }

    private static void readValues(JsonReader reader, Consumer<String> read) throws IOException {
        if (reader.peek() != JsonToken.BEGIN_ARRAY) {
            throw new MalformedJsonException("Expected an array of player head values");
        }
        reader.beginArray();
        while (reader.hasNext()) {
            if (reader.peek() != JsonToken.STRING) {
                reader.skipValue();
                continue;
            }
            String value = reader.nextString();
            if (!value.isBlank()) {
                read.accept(value);
            }
        }
        reader.endArray();
    }

    public void write(Path file) throws IOException {
        Map<String, Aliases> aliases = new HashMap<>();
        this.names.forEach((name, hash) -> aliases.computeIfAbsent(hash, ignored -> new Aliases()).names.add(name));
        this.uuids.forEach((id, hash) -> aliases.computeIfAbsent(hash, ignored -> new Aliases()).uuids.add(id));
        this.models.forEach((hash, models) -> aliases.computeIfAbsent(hash, ignored -> new Aliases()).models = new ArrayList<>(models));
        AtomicFile.write(file, output -> {
            try (JsonWriter writer = new JsonWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8))) {
                writer.beginObject();
                writer.name("heads").beginObject();
                for (String hash : this.hashes) {
                    writeHead(writer, hash, aliases.remove(hash));
                }
                writer.endObject();
                // 剩余映射属于 .cedata 已经注册的固定皮肤。
                if (!aliases.isEmpty()) {
                    writer.name("fixed").beginObject();
                    for (Map.Entry<String, Aliases> entry : new TreeMap<>(aliases).entrySet()) {
                        writeHead(writer, entry.getKey(), entry.getValue());
                    }
                    writer.endObject();
                }
                writer.endObject();
            }
        });
    }

    private static void writeHead(JsonWriter writer, String hash, Aliases aliases) throws IOException {
        writer.name(hash).beginObject();
        if (aliases != null) {
            writeAliases(writer, "names", aliases.names);
            writeAliases(writer, "uuids", aliases.uuids);
            writeAliases(writer, "models", aliases.models);
        }
        writer.endObject();
    }

    private static <T extends Comparable<T>> void writeAliases(JsonWriter writer, String field, List<T> aliases) throws IOException {
        if (aliases.isEmpty()) {
            return;
        }
        aliases.sort(Comparator.naturalOrder());
        writer.name(field).beginArray();
        for (T alias : aliases) {
            writer.value(alias.toString());
        }
        writer.endArray();
    }

    private static final class Aliases {
        private final List<String> names = new ArrayList<>(1);
        private final List<UUID> uuids = new ArrayList<>(1);
        private List<String> models = List.of();
    }
}
