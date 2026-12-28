package net.momirealms.craftengine.core.pack;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.core.util.GsonHelper;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.function.Function;

record DefaultResources(Path root, Function<String, InputStream> resources) {

    int saveMissing(String path) throws IOException {
        Path output = this.root;
        if (!path.isEmpty()) {
            if (!path.startsWith("/")) {
                throw new IOException("Invalid resource path " + path);
            }
            for (String segment : path.substring(1).split("/", -1)) {
                if (!PackSource.isValidName(segment)) {
                    throw new IOException("Invalid resource path " + path);
                }
                output = output.resolve(segment);
                if (Files.exists(output, LinkOption.NOFOLLOW_LINKS) && !PackSource.isPlainDirectory(output)) {
                    throw new IOException("Invalid resource directory " + output);
                }
            }
        }
        return this.saveFileByIndexFile("resources" + path, output);
    }

    private int saveFileByIndexFile(String path, Path output) throws IOException {
        InputStream stream = this.resources.apply(path + "/_index.json");
        if (stream == null) {
            throw new IOException("Missing default resource index for " + path);
        }
        int saved = 0;
        try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            JsonObject json = GsonHelper.get().fromJson(reader, JsonObject.class);
            Files.createDirectories(output);
            if (!output.equals(this.root) && !PackSource.isPlainDirectory(output)) {
                throw new IOException("Invalid resource directory " + output);
            }
            for (JsonElement directory : json.getAsJsonArray("directory")) {
                String name = directory.getAsString();
                saved += this.saveFileByIndexFile(path + "/" + name, output.resolve(name));
            }
            for (JsonElement file : json.getAsJsonArray("file")) {
                String name = file.getAsString();
                Path destination = output.resolve(name);
                if (Files.isRegularFile(destination, LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }
                try (InputStream input = this.resources.apply(path + "/" + name)) {
                    if (input == null) {
                        throw new IOException("Missing default resource " + path + "/" + name);
                    }
                    Files.copy(input, destination);
                    saved++;
                }
            }
        }
        return saved;
    }
}
