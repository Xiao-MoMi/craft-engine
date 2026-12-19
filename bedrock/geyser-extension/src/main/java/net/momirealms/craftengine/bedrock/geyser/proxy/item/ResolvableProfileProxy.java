package net.momirealms.craftengine.bedrock.geyser.proxy.item;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import org.jetbrains.annotations.Nullable;

@ReflectionProxy(name = "org.geysermc.mcprotocollib.protocol.data.game.entity.player.ResolvableProfile")
public interface ResolvableProfileProxy {
    ResolvableProfileProxy INSTANCE = ASMProxyFactory.create(ResolvableProfileProxy.class);

    @Nullable
    @MethodInvoker(name = "getBody")
    Object body(Object profile);
}
