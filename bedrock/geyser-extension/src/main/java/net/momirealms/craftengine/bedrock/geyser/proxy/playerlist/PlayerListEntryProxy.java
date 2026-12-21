package net.momirealms.craftengine.bedrock.geyser.proxy.playerlist;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "org.geysermc.mcprotocollib.protocol.data.game.PlayerListEntry")
public interface PlayerListEntryProxy {
    PlayerListEntryProxy INSTANCE = ASMProxyFactory.create(PlayerListEntryProxy.class);

    @MethodInvoker(name = "getDisplayName")
    Object displayName(Object source);
}
