package net.momirealms.craftengine.bedrock.geyser.proxy.text;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = {
        "org.geysermc.geyser.platform.spigot.shaded.net.kyori.adventure.text.ComponentLike",
        "org.geysermc.geyser.platform.bungeecord.shaded.net.kyori.adventure.text.ComponentLike",
        "org.geysermc.geyser.platform.velocity.shaded.net.kyori.adventure.text.ComponentLike",
        "net.kyori.adventure.text.ComponentLike"
})
public interface AdventureComponentLikeProxy {
    AdventureComponentLikeProxy INSTANCE = ASMProxyFactory.create(AdventureComponentLikeProxy.class);

    @MethodInvoker(name = "asComponent")
    Object asComponent(Object component);
}
