package net.momirealms.craftengine.bedrock.geyser.proxy.scoreboard;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.scoreboard.ClientboundSetObjectivePacket")
public interface ObjectivePacketProxy {
    ObjectivePacketProxy INSTANCE = ASMProxyFactory.create(ObjectivePacketProxy.class);

    @MethodInvoker(name = "getDisplayName")
    Object displayName(Object packet);
}

