package net.momirealms.craftengine.bedrock.geyser.proxy.playerlist;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundTabListPacket")
public interface TabListPacketProxy {
    TabListPacketProxy INSTANCE = ASMProxyFactory.create(TabListPacketProxy.class);

    @MethodInvoker(name = "getHeader")
    Object header(Object source);

    @MethodInvoker(name = "getFooter")
    Object footer(Object source);
}
