package net.momirealms.craftengine.bedrock;

import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;
import com.google.gson.stream.MalformedJsonException;

import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;

public record PlayerHeadList(List<String> hashes, Map<String, String> names, Map<UUID, String> uuids, Map<String, Set<String>> models, Set<String> ordinary) {
    public static final String FILE_NAME = "player_heads.json";
    public static final PlayerHeadList EMPTY = new PlayerHeadList(List.of(), Map.of(), Map.of(), Map.of(), Set.of());
    private static final int FORMAT_VERSION = 1;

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
            PlayerHeadList result = new PlayerHeadList(new ArrayList<>(), new HashMap<>(), new HashMap<>(), new HashMap<>(), new LinkedHashSet<>());
            int version = 0;
            boolean foundHeads = false;
            reader.beginObject();
            while (reader.hasNext()) {
                switch (reader.nextName()) {
                    case "format_version" -> {
                        if (reader.peek() != JsonToken.NUMBER) {
                            throw new MalformedJsonException("Expected numeric player head list version");
                        }
                        version = reader.nextInt();
                    }
                    case "heads" -> {
                        result.readGroup(reader, false);
                        foundHeads = true;
                    }
                    case "fixed" -> result.readGroup(reader, true);
                    default -> reader.skipValue();
                }
            }
            reader.endObject();
            if (version != FORMAT_VERSION) {
                throw new MalformedJsonException("Unsupported player head list format. Publish the head list again.");
            }
            if (!foundHeads) {
                throw new MalformedJsonException("Missing player head group 'heads'");
            }
            if (reader.peek() != JsonToken.END_DOCUMENT) {
                throw new MalformedJsonException("Unexpected trailing player head data");
            }
            return result;
        } catch (EOFException | IllegalStateException | NumberFormatException error) {
            throw new MalformedJsonException("Invalid player head list: " + error.getMessage(), error);
        }
    }

    private void readGroup(JsonReader reader, boolean fixed) throws IOException {
        if (reader.peek() != JsonToken.BEGIN_OBJECT) {
            throw new MalformedJsonException("Expected a player head group");
        }
        reader.beginObject();
        while (reader.hasNext()) {
            String hash = reader.nextName();
            if (!isValidHash(hash)) {
                throw new MalformedJsonException("Invalid player head hash at " + reader.getPath());
            }
            if (!fixed) {
                this.hashes.add(hash);
            }
            reader.beginObject();
            while (reader.hasNext()) {
                switch (reader.nextName()) {
                    case "ordinary" -> {
                        if (reader.nextBoolean() && !fixed) {
                            this.ordinary.add(hash);
                        }
                    }
                    case "names" -> readValues(reader, name -> this.names.put(name.toLowerCase(Locale.ROOT), hash));
                    case "uuids" -> readValues(reader, value -> {
                        UUID id = parseUuid(value);
                        if (id == null) {
                            throw new IllegalStateException("Invalid player head UUID at " + reader.getPath());
                        }
                        this.uuids.put(id, hash);
                    });
                    case "models" -> {
                        Set<String> ids = new HashSet<>();
                        readValues(reader, ids::add);
                        if (!ids.isEmpty()) {
                            this.models.put(hash, Set.copyOf(ids));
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
                throw new MalformedJsonException("Expected a string at " + reader.getPath());
            }
            String value = reader.nextString();
            if (value.isBlank()) {
                throw new MalformedJsonException("Empty player head value at " + reader.getPath());
            }
            read.accept(value);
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
                writer.name("format_version").value(FORMAT_VERSION);
                writer.name("heads").beginObject();
                for (String hash : this.hashes) {
                    writeHead(writer, hash, aliases.remove(hash), this.ordinary.contains(hash));
                }
                writer.endObject();
                // 剩余映射属于 .cedata 已经注册的固定皮肤。
                if (!aliases.isEmpty()) {
                    writer.name("fixed").beginObject();
                    for (Map.Entry<String, Aliases> entry : new TreeMap<>(aliases).entrySet()) {
                        writeHead(writer, entry.getKey(), entry.getValue(), false);
                    }
                    writer.endObject();
                }
                writer.endObject();
            }
        });
    }

    private static void writeHead(JsonWriter writer, String hash, Aliases aliases, boolean ordinary) throws IOException {
        writer.name(hash).beginObject();
        if (ordinary) {
            writer.name("ordinary").value(true);
        }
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
