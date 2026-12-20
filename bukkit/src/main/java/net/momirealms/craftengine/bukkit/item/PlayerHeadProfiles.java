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
    private final Map<Profile, Lookup> pending = new HashMap<>();
    private final ExecutorService workers = Executors.newFixedThreadPool(4, Thread.ofVirtual().name("craft-engine-profile-worker-", 0).factory());

    PlayerHeadProfiles(PlayerHeadUsage usage, PlayerHeadResolver resolver) {
        this.usage = usage;
        this.resolver = resolver;
    }

    void record(Item item, UUID viewer, String viewerName) {
        Object component = item.getExactComponent(DataComponentTypes.PROFILE);
        if (component == null) {
            return;
        }
        Profile profile = this.profiles.getIfPresent(component);
        if (profile == null) {
            profile = Profile.read(item.getComponentAsJson(DataComponentTypes.PROFILE));
            this.profiles.put(component, profile);
        }
        if (profile == Profile.EMPTY || profile.isViewer(viewer, viewerName)) {
            return;
        }
        String model = this.usage.model(item);
        if (profile.hash() != null) {
            this.usage.record(viewer, profile.hash(), null, null, model);
            return;
        }
        String hash = this.cachedOrEnqueue(profile, viewer, model);
        if (hash != null && !hash.isEmpty()) {
            this.usage.record(viewer, hash, profile.id(), profile.name(), model);
        }
    }

    @Nullable
    private String cachedOrEnqueue(Profile profile, UUID viewer, @Nullable String model) {
        String hash = this.hashes.getIfPresent(profile);
        if (hash != null) {
            return hash;
        }
        synchronized (this.pending) {
            // 等锁期间查询可能已完成，先重查缓存再决定是否入队。
            hash = this.hashes.getIfPresent(profile);
            if (hash != null) {
                return hash;
            }
            Lookup lookup = this.pending.get(profile);
            if (lookup != null) {
                lookup.add(viewer, model);
            } else if (this.pending.size() < MAX_PENDING) {
                lookup = new Lookup(profile, viewer, model);
                this.pending.put(profile, lookup);
                this.workers.execute(lookup);
            }
            return null;
        }
    }

    @Nullable
    private String resolve(Profile profile) {
        String hash = null;
        try {
            hash = this.resolver.resolve(profile.id(), profile.name());
            return hash;
        } finally {
            synchronized (this.pending) {
                this.pending.remove(profile);
                this.hashes.put(profile, hash == null ? "" : hash);
            }
        }
    }

    void close() {
        this.workers.shutdownNow();
    }

    private final class Lookup implements Runnable {
        private final Profile profile;
        private final UUID firstViewer;
        private Set<UUID> otherViewers;
        private String firstModel;
        private Set<String> otherModels;

        private Lookup(Profile profile, UUID firstViewer, @Nullable String model) {
            this.profile = profile;
            this.firstViewer = firstViewer;
            this.firstModel = model;
        }

        private void add(UUID viewer, @Nullable String model) {
            // 解析按身份合并，同一查看者也可能在不同槽位看到多种头像布局。
            if (this.firstModel == null) {
                this.firstModel = model;
            } else if (model != null && !model.equals(this.firstModel)) {
                if (this.otherModels == null) {
                    this.otherModels = new HashSet<>(4);
                }
                this.otherModels.add(model);
            }
            if (this.firstViewer.equals(viewer)) {
                return;
            }
            if (this.otherViewers == null) {
                this.otherViewers = new HashSet<>(4);
            }
            this.otherViewers.add(viewer);
        }

        @Override
        public void run() {
            String hash = PlayerHeadProfiles.this.resolve(this.profile);
            if (hash == null) {
                return;
            }
            PlayerHeadUsage usage = PlayerHeadProfiles.this.usage;
            usage.record(this.firstViewer, hash, this.profile.id(), this.profile.name(), this.firstModel);
            if (this.otherModels != null) {
                for (String model : this.otherModels) {
                    usage.record(this.firstViewer, hash, null, null, model);
                }
            }
            if (this.otherViewers != null) {
                for (UUID viewer : this.otherViewers) {
                    usage.record(viewer, hash);
                }
            }
        }
    }

    private record Profile(@Nullable String hash, @Nullable UUID id, @Nullable String name) {
        private static final Profile EMPTY = new Profile(null, null, null);

        boolean isViewer(UUID viewer, String viewerName) {
            return this.id != null ? this.id.equals(viewer) : this.name != null && this.name.equalsIgnoreCase(viewerName);
        }

        static Profile read(JsonElement value) {
            if (value instanceof JsonPrimitive name && name.isString()) {
                return named(null, name.getAsString());
            }
            if (!(value instanceof JsonObject profile) || profile.has("texture")) {
                return EMPTY;
            }
            String texture = PlayerHeadSkins.textureValue(profile);
            String hash = texture == null ? null : PlayerHeadSkins.skinHash(texture);
            if (texture != null && hash == null) {
                return EMPTY;
            }
            if (profile.get("id") instanceof JsonArray parts) {
                UUID id = UUIDUtils.uuidFromIntArray(new int[]{parts.get(0).getAsInt(), parts.get(1).getAsInt(), parts.get(2).getAsInt(), parts.get(3).getAsInt()});
                if (!UUIDUtils.EMPTY.equals(id)) {
                    return new Profile(hash, id, null);
                }
            }
            return named(hash, profile.has("name") ? profile.get("name").getAsString() : null);
        }

        private static Profile named(@Nullable String hash, @Nullable String name) {
            if (name == null || name.isBlank()) {
                return hash == null ? EMPTY : new Profile(hash, null, null);
            }
            return new Profile(hash, null, name.toLowerCase(Locale.ROOT));
        }
    }
}
