package net.momirealms.craftengine.bedrock.geyser.proxy.scoreboard;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.scoreboard.ClientboundSetPlayerTeamPacket")
public interface TeamPacketProxy {
    TeamPacketProxy INSTANCE = ASMProxyFactory.create(TeamPacketProxy.class);

    @MethodInvoker(name = "getPlayerPrefix")
    Object prefix(Object packet);

    @MethodInvoker(name = "getPlayerSuffix")
    Object suffix(Object packet);
}

