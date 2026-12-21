package net.momirealms.craftengine.core.util;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.locale.TranslationManager;

import java.io.EOFException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ResourcePackJsonUtils {

    private ResourcePackJsonUtils() {
    }

    public static JsonObject readJsonObjectOrWarn(Path path) {
        try {
            JsonObject jsonObject = GsonHelper.readJsonObjectFromFile(path);
            if (jsonObject == null) {
                TranslationManager.warn("resource_pack.not_a_json_object", path.toString());
            }
            return jsonObject;
        } catch (IOException | JsonParseException | IllegalStateException e) {
            TranslationManager.warn("resource_pack.malformatted_json", path.toString());
        }
        return null;
    }

    @SuppressWarnings("deprecation")
    public static <T> T readJsonObjectOrWarn(Path path, ObjectReader<T> objectReader) {
        boolean empty = true;
        try (JsonReader reader = new JsonReader(GsonHelper.openJsonFile(path))) {
            // Match JsonParser: lenient document parsing, followed by a strict trailing-content check.
            reader.setLenient(true);
            JsonToken token = reader.peek();
            empty = false;
            if (token != JsonToken.BEGIN_OBJECT) {
                JsonElement element = JsonParser.parseReader(reader);
                reader.setLenient(false);
                if (!element.isJsonNull() && reader.peek() != JsonToken.END_DOCUMENT) {
                    throw new JsonParseException("Trailing JSON content");
                }
                TranslationManager.warn("resource_pack.not_a_json_object", path.toString());
                return null;
            }
            T result = objectReader.read(reader);
            reader.setLenient(false);
            if (reader.peek() != JsonToken.END_DOCUMENT) {
                throw new JsonParseException("Trailing JSON content");
            }
            return result;
        } catch (EOFException e) {
            TranslationManager.warn(empty ? "resource_pack.not_a_json_object" : "resource_pack.malformatted_json", path.toString());
        } catch (IOException | JsonParseException | IllegalStateException e) {
            TranslationManager.warn("resource_pack.malformatted_json", path.toString());
        }
        return null;
    }

    @FunctionalInterface
    public interface ObjectReader<T> {

        T read(JsonReader reader) throws IOException;
    }

    public static void writeJsonSafely(JsonElement json, Path path) {
        writeJsonSafely(json, path, false);
    }

    public static void writeGeneratedJsonSafely(JsonElement json, Path path) {
        writeJsonSafely(json, path, true);
    }

    public static void writeGeneratedJsonTextSafely(String json, Path path) {
        if (prepareParent(path, true)) {
            try {
                Files.writeString(path, json);
            } catch (IOException e) {
                CraftEngine.instance().logger().warn("Failed to write json file " + json + " to " + path, e);
            }
        }
    }

    private static boolean prepareParent(Path path, boolean generated) {
        try {
            Path parent = path.getParent();
            if (!generated || !Files.isDirectory(parent)) {
                Files.createDirectories(parent);
            }
            return true;
        } catch (IOException e) {
            CraftEngine.instance().logger().error("Error creating " + path.toAbsolutePath(), e);
            return false;
        }
    }

    private static void writeJsonSafely(JsonElement json, Path path, boolean generated) {
        if (!prepareParent(path, generated)) {
            return;
        }
        try {
            if (generated) {
                GsonHelper.writeGeneratedJsonFile(json, path);
            } else {
                GsonHelper.writeJsonFile(json, path);
            }
        } catch (IOException e) {
            CraftEngine.instance().logger().warn("Failed to write json file " + json.toString() + " to " + path, e);
        }
    }
}
