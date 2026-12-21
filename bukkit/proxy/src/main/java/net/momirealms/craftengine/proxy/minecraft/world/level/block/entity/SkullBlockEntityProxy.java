package net.momirealms.craftengine.proxy.minecraft.world.level.block.entity;

import com.mojang.authlib.GameProfile;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@ReflectionProxy(name = "net.minecraft.world.level.block.entity.SkullBlockEntity")
public interface SkullBlockEntityProxy {
    SkullBlockEntityProxy INSTANCE = ASMProxyFactory.create(SkullBlockEntityProxy.class);

    @MethodInvoker(name = "fetchGameProfile", isStatic = true, activeIf = "min_version=1.21.4 && max_version=1.21.8")
    CompletableFuture<Optional<GameProfile>> fetchGameProfile(String name);

    @MethodInvoker(name = "fetchGameProfile", isStatic = true, activeIf = "min_version=1.21.4 && max_version=1.21.8 && has_patch=paper")
    CompletableFuture<Optional<GameProfile>> fetchGameProfile(UUID id, @Nullable String name);

    @MethodInvoker(name = "fetchGameProfile", isStatic = true, activeIf = "min_version=1.21.4 && max_version=1.21.8 && !has_patch=paper")
    CompletableFuture<Optional<GameProfile>> fetchGameProfile(UUID id);
}
