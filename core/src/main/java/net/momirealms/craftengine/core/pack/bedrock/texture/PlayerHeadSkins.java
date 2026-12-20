package net.momirealms.craftengine.core.pack.bedrock.texture;

import com.google.gson.*;
import net.momirealms.craftengine.bedrock.BedrockPackLayout;
import net.momirealms.craftengine.bedrock.PlayerHeadTexture;
import net.momirealms.craftengine.core.pack.bedrock.model.JavaModel;
import net.momirealms.craftengine.core.pack.host.HttpClientManager;
import net.momirealms.craftengine.core.plugin.locale.TranslationManager;
import net.momirealms.craftengine.core.util.ClientPngReader;
import net.momirealms.craftengine.core.util.ImageUtils;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class PlayerHeadSkins {
    public static final Key DEFAULT = Key.minecraft("entity/player/wide/steve");
    private static final Pattern SKIN_URL = Pattern.compile("https?://textures\\.minecraft\\.net/texture/([a-f0-9]{32,64})", Pattern.CASE_INSENSITIVE);
    private final Map<Key, String> hashes = new HashMap<>();

    public static void writeViewerFallback(JavaPackTextureSource textures, Path pack) throws IOException {
        BufferedImage steve = textures.read(new JavaModel.Texture(DEFAULT, false, true), TextureUsage.ITEM).image();
        ImageUtils.writePng(steve, pack.resolve(BedrockPackLayout.VIEWER_HEAD_TEXTURE + ".png"));
        ImageUtils.writePng(PlayerHeadTexture.face(steve), pack.resolve(BedrockPackLayout.VIEWER_FACE_TEXTURE + ".png"));
    }

    @Nullable
    public Key resolve(JsonElement profile, Key item) {
        if (!(profile instanceof JsonObject object)) {
            return null;
        }
        if (object.get("texture") instanceof JsonPrimitive texture) {
            return Key.of(texture.getAsString());
        }
        String value = textureValue(object);
        if (value == null) {
            return null;
        }
        String hash = skinHash(value);
        if (hash == null) {
            TranslationManager.warn("resource_pack.bedrock.texture.invalid_skin", item.asString());
            return DEFAULT;
        }
        Key key = Key.ce("player_skin/" + hash);
        this.hashes.put(key, hash);
        return key;
    }

    public List<String> hashes() {
        return this.hashes.values().stream().sorted().toList();
    }

    @Nullable
    public static String skinHash(JsonObject profile) {
        String value = textureValue(profile);
        return value == null ? null : skinHash(value);
    }

    @Nullable
    public static String textureValue(JsonObject profile) {
        if (profile.has("texture") || !(profile.get("properties") instanceof JsonArray properties)) {
            return null;
        }
        for (JsonElement element : properties) {
            JsonObject property = element.getAsJsonObject();
            if ("textures".equals(property.get("name").getAsString())) {
                return property.get("value").getAsString();
            }
        }
        return null;
    }

    @Nullable
    public static String skinHash(String value) {
        try {
            String json = new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8);
            if (JsonParser.parseString(json) instanceof JsonObject root
                    && root.get("textures") instanceof JsonObject textures
                    && textures.get("SKIN") instanceof JsonObject skin
                    && skin.get("url") instanceof JsonPrimitive url) {
                Matcher matcher = SKIN_URL.matcher(url.getAsString());
                if (matcher.matches()) {
                    return matcher.group(1).toLowerCase(Locale.ROOT);
                }
            }
        } catch (IllegalArgumentException | JsonParseException ignored) {
            return null;
        }
        return null;
    }

    @Nullable
    String hash(Key key) {
        return this.hashes.get(key);
    }

    static BufferedImage read(Path directory, String hash) throws IOException {
        Path path = directory.resolve(hash + ".png");
        if (Files.isRegularFile(path)) {
            return decode(Files.readAllBytes(path));
        }
        URI uri = URI.create("https://textures.minecraft.net/texture/" + hash);
        HttpRequest request = HttpClientManager.requestBuilder().uri(uri).timeout(Duration.ofSeconds(10)).GET().build();
        HttpResponse<byte[]> response;
        try {
            response = HttpClientManager.send(request, HttpResponse.BodyHandlers.ofByteArray());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while downloading player skin", exception);
        }
        if (response.statusCode() != 200) {
            throw new IOException("HTTP " + response.statusCode());
        }
        BufferedImage skin = decode(response.body());
        Files.createDirectories(directory);
        Path temporary = Files.createTempFile(directory, "skin-", ".tmp");
        try {
            Files.write(temporary, response.body());
            Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
        return skin;
    }

    private static BufferedImage decode(byte[] bytes) throws IOException {
        BufferedImage image = ClientPngReader.read(new ByteArrayInputStream(bytes));
        if (image == null || image.getWidth() != 64 || (image.getHeight() != 32 && image.getHeight() != 64)) {
            throw new IOException("Invalid player skin PNG");
        }
        return image;
    }
}
