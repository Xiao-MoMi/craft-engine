package net.momirealms.craftengine.bukkit.item;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.util.UndashedUuid;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.pack.bedrock.texture.PlayerHeadSkins;
import net.momirealms.craftengine.core.pack.host.HttpClientManager;
import net.momirealms.craftengine.core.plugin.network.NetworkManager;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;

final class PlayerHeadResolver {
    private static final Pattern JAVA_NAME = Pattern.compile("[a-z0-9_]{1,16}");
    private final NetworkManager network;

    PlayerHeadResolver(NetworkManager network) {
        this.network = network;
    }

    @Nullable
    String resolve(@Nullable UUID id, @Nullable String name) {
        try {
            Player online = id != null ? this.network.getOnlineUser(id) : this.onlineByName(name);
            if (online != null && online.propertyMap() != null) {
                String texture = ServerHeadProfiles.texture(online.propertyMap());
                if (texture != null) {
                    return PlayerHeadSkins.skinHash(texture);
                }
            }
            String texture = id != null ? ServerHeadProfiles.texture(id) : this.textureByName(name);
            return texture == null ? null : PlayerHeadSkins.skinHash(texture);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (IOException | ExecutionException | TimeoutException | JsonParseException | IllegalArgumentException e) {
            return null;
        }
    }

    @Nullable
    private Player onlineByName(String name) {
        for (Player player : this.network.onlineUsers()) {
            if (name.equalsIgnoreCase(player.name())) {
                return player;
            }
        }
        return null;
    }

    @Nullable
    private String textureByName(String name) throws IOException, InterruptedException, ExecutionException, TimeoutException {
        if (!JAVA_NAME.matcher(name).matches()) {
            return null;
        }
        String texture = ServerHeadProfiles.texture(name);
        if (texture != null) {
            return texture;
        }
        // 离线服可能只返回离线 UUID，按正版名字找到 UUID 后仍复用服务端皮肤缓存。
        HttpRequest request = HttpClientManager.requestBuilder()
                .uri(URI.create("https://api.mojang.com/users/profiles/minecraft/" + name))
                .timeout(Duration.ofSeconds(5))
                .build();
        HttpResponse<String> response = HttpClientManager.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200 || !(JsonParser.parseString(response.body()) instanceof JsonObject profile) || !(profile.get("id") instanceof JsonPrimitive id)) {
            return null;
        }
        return ServerHeadProfiles.texture(UndashedUuid.fromString(id.getAsString()));
    }
}
