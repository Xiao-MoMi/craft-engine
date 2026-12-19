package net.momirealms.craftengine.bukkit.item;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Expiry;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.pack.bedrock.item.PlayerHeadUsage;
import net.momirealms.craftengine.core.pack.bedrock.texture.PlayerHeadSkins;
import net.momirealms.craftengine.core.util.UUIDUtils;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class PlayerHeadProfiles {
    private static final int MAX_PENDING = 1024;
    private static final Duration SUCCESS_TTL = Duration.ofMinutes(10);
    private static final Duration FAILURE_TTL = Duration.ofMinutes(1);
    private final PlayerHeadUsage usage;
    private final PlayerHeadResolver resolver;
    private final Cache<Object, Profile> profiles = Caffeine.newBuilder()
            .maximumSize(1024)
            .expireAfterAccess(Duration.ofMinutes(5))
            .build();
    private final Cache<Profile, String> hashes = Caffeine.newBuilder()
            .maximumSize(1024)
            .expireAfter(Expiry.creating((Profile key, String hash) -> hash.isEmpty() ? FAILURE_TTL : SUCCESS_TTL))
            .build();
    private final Map<Profile, Set<UUID>> pending = new HashMap<>();
    private final ExecutorService workers = Executors.newFixedThreadPool(4, Thread.ofVirtual().name("craft-engine-profile-worker-", 0).factory());

    PlayerHeadProfiles(PlayerHeadUsage usage, PlayerHeadResolver resolver) {
        this.usage = usage;
        this.resolver = resolver;
    }

    void record(Item item, UUID viewer) {
        Object component = item.getExactComponent(DataComponentTypes.PROFILE);
        if (component == null) {
            return;
        }
        Profile profile = this.profiles.getIfPresent(component);
        if (profile == null) {
            profile = Profile.read(item.getComponentAsJson(DataComponentTypes.PROFILE));
            this.profiles.put(component, profile);
        }
        if (profile.hash() != null) {
            this.usage.record(viewer, profile.hash());
        } else if (profile != Profile.EMPTY) {
            this.recordUnresolved(profile, viewer);
        }
    }

    private void recordUnresolved(Profile profile, UUID viewer) {
        String hash;
        synchronized (this.pending) {
            hash = this.hashes.getIfPresent(profile);
            if (hash == null) {
                this.enqueue(profile, viewer);
                return;
            }
        }
        if (!hash.isEmpty()) {
            this.usage.record(viewer, hash);
        }
    }

    private void enqueue(Profile profile, UUID viewer) {
        Set<UUID> viewers = this.pending.get(profile);
        if (viewers != null) {
            viewers.add(viewer);
            return;
        }
        if (this.pending.size() >= MAX_PENDING) {
            return;
        }
        viewers = new HashSet<>(4);
        viewers.add(viewer);
        this.pending.put(profile, viewers);
        this.workers.execute(() -> this.resolve(profile));
    }

    private void resolve(Profile profile) {
        String hash = null;
        Set<UUID> viewers;
        try {
            hash = this.resolver.resolve(profile.id(), profile.name());
        } finally {
            // 发布缓存和移出待查集合必须同时完成，避免漏掉等待中的查看者。
            synchronized (this.pending) {
                viewers = this.pending.remove(profile);
                this.hashes.put(profile, hash == null ? "" : hash);
            }
        }
        if (hash != null) {
            for (UUID viewer : viewers) {
                this.usage.record(viewer, hash);
            }
        }
    }

    void close() {
        this.workers.shutdownNow();
    }

    private record Profile(@Nullable String hash, @Nullable UUID id, @Nullable String name) {
        private static final Profile EMPTY = new Profile(null, null, null);

        static Profile read(JsonElement value) {
            if (value instanceof JsonPrimitive name && name.isString()) {
                return named(name.getAsString());
            }
            if (!(value instanceof JsonObject profile) || profile.has("texture")) {
                return EMPTY;
            }
            String texture = PlayerHeadSkins.textureValue(profile);
            if (texture != null) {
                String hash = PlayerHeadSkins.skinHash(texture);
                return hash == null ? EMPTY : new Profile(hash, null, null);
            }
            if (profile.get("id") instanceof JsonArray parts) {
                UUID id = UUIDUtils.uuidFromIntArray(new int[]{parts.get(0).getAsInt(), parts.get(1).getAsInt(), parts.get(2).getAsInt(), parts.get(3).getAsInt()});
                if (!UUIDUtils.EMPTY.equals(id)) {
                    return new Profile(null, id, null);
                }
            }
            return profile.has("name") ? named(profile.get("name").getAsString()) : EMPTY;
        }

        private static Profile named(String name) {
            return name.isBlank() ? EMPTY : new Profile(null, null, name.toLowerCase(Locale.ROOT));
        }
    }
}
