package net.momirealms.craftengine.proxy.minecraft.server.players;

import com.mojang.authlib.GameProfile;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

import java.util.Optional;
import java.util.UUID;

@ReflectionProxy(name = "net.minecraft.server.players.ProfileResolver", activeIf = "min_version=1.21.9")
public interface ProfileResolverProxy {
    ProfileResolverProxy INSTANCE = ASMProxyFactory.create(ProfileResolverProxy.class);

    @MethodInvoker(name = "fetchById")
    Optional<GameProfile> fetchById(Object target, UUID id);

    @MethodInvoker(name = "fetchByName")
    Optional<GameProfile> fetchByName(Object target, String name);
}
