package net.momirealms.craftengine.bukkit.item;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import net.momirealms.craftengine.bukkit.util.LegacyAuthLibUtils;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.minecraft.server.MinecraftServerProxy;
import net.momirealms.craftengine.proxy.minecraft.server.ServicesProxy;
import net.momirealms.craftengine.proxy.minecraft.server.players.ProfileResolverProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.entity.SkullBlockEntityProxy;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

final class ServerHeadProfiles {
    private ServerHeadProfiles() {
    }

    @Nullable
    static String texture(UUID id) throws InterruptedException, ExecutionException, TimeoutException {
        if (VersionHelper.isOrAbove1_21_9) {
            return texture(ProfileResolverProxy.INSTANCE.fetchById(resolver(), id));
        }
        CompletableFuture<Optional<GameProfile>> future = VersionHelper.hasPaperPatch
                ? SkullBlockEntityProxy.INSTANCE.fetchGameProfile(id, null)
                : SkullBlockEntityProxy.INSTANCE.fetchGameProfile(id);
        return texture(future.get(10, TimeUnit.SECONDS));
    }

    @Nullable
    static String texture(String name) throws InterruptedException, ExecutionException, TimeoutException {
        if (VersionHelper.isOrAbove1_21_9) {
            return texture(ProfileResolverProxy.INSTANCE.fetchByName(resolver(), name));
        }
        return texture(SkullBlockEntityProxy.INSTANCE.fetchGameProfile(name).get(10, TimeUnit.SECONDS));
    }

    private static Object resolver() {
        Object services = MinecraftServerProxy.INSTANCE.services(MinecraftServerProxy.INSTANCE.getServer());
        return ServicesProxy.INSTANCE.profileResolver(services);
    }

    @Nullable
    private static String texture(Optional<GameProfile> result) {
        if (result.isEmpty()) {
            return null;
        }
        GameProfile profile = result.get();
        return texture(VersionHelper.isOrAbove1_21_9 ? profile.properties() : LegacyAuthLibUtils.getProperties(profile));
    }

    @Nullable
    static String texture(PropertyMap properties) {
        for (Property texture : properties.get("textures")) {
            return texture.value();
        }
        return null;
    }
}
