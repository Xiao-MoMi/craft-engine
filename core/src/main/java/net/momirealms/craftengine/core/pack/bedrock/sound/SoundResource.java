package net.momirealms.craftengine.core.pack.bedrock.sound;

import com.google.gson.JsonElement;
import com.google.gson.JsonIOException;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.IndexedZipFile;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;

public interface SoundResource {

    InputStream open() throws IOException;

    @Nullable
    default JsonObject readJson() throws IOException {
        try (Reader reader = new InputStreamReader(this.open(), StandardCharsets.UTF_8.newDecoder())) {
            JsonElement value = JsonParser.parseReader(reader);
            return value.isJsonObject() ? value.getAsJsonObject() : null;
        } catch (JsonIOException exception) {
            if (exception.getCause() instanceof IOException failure) {
                throw failure;
            }
            throw exception;
        }
    }

    record Indexed(Path path) implements SoundResource {

        @Override
        public InputStream open() throws IOException {
            return Files.newInputStream(this.path);
        }

        @Nullable
        @Override
        public JsonObject readJson() throws IOException {
            return GsonHelper.readJsonObjectFromFile(this.path);
        }
    }

    record Archived(IndexedZipFile zip, ZipEntry entry) implements SoundResource {

        @Override
        public InputStream open() throws IOException {
            return this.zip.getInputStream(this.entry);
        }
    }
}
