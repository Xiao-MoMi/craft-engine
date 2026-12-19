package net.momirealms.craftengine.bukkit.item;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.pack.bedrock.texture.PlayerHeadSkins;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;

final class PlayerHeadProfiles {
    private final Cache<Object, String> hashes = Caffeine.newBuilder()
            .maximumSize(1024)
            .expireAfterAccess(Duration.ofMinutes(5))
            .build();

    @Nullable
    String skinHash(Item item) {
        Object component = item.getExactComponent(DataComponentTypes.PROFILE);
        if (component == null) {
            return null;
        }
        String cached = this.hashes.getIfPresent(component);
        if (cached != null) {
            return cached.isEmpty() ? null : cached;
        }
        JsonElement value = item.getComponentAsJson(DataComponentTypes.PROFILE);
        String hash = value instanceof JsonObject profile ? PlayerHeadSkins.skinHash(profile) : null;
        this.hashes.put(component, hash == null ? "" : hash);
        return hash;
    }
}
