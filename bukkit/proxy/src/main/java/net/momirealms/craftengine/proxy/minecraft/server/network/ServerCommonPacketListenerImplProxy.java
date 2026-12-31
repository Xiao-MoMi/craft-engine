package net.momirealms.craftengine.proxy.minecraft.server.network;

import io.netty.channel.SimpleChannelInboundHandler;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.PacketProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.common.ServerboundResourcePackPacketProxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.*;

@ReflectionProxy(name = "net.minecraft.server.network.ServerCommonPacketListenerImpl", activeIf = "min_version=1.20.2")
public interface ServerCommonPacketListenerImplProxy extends ServerPlayerConnectionProxy {
    ServerCommonPacketListenerImplProxy INSTANCE = ASMProxyFactory.create(ServerCommonPacketListenerImplProxy.class);

    @MethodInvoker(name = "send", activeIf = "min_version=1.20.2")
    void sendPacket(Object target, @Type(clazz = PacketProxy.class) Object packet);

    @MethodInvoker(name = "handleResourcePackResponse", isSpecial = true, activeIf = "min_version=1.20.2")
    void handleResourcePackResponse(Object target, @Type(clazz = ServerboundResourcePackPacketProxy.class) Object packet);

    @FieldGetter(name = "connection", activeIf = "min_version=1.20.2")
    SimpleChannelInboundHandler<Object> getConnection(Object target);

    @FieldGetter(name = "closed", activeIf = "min_version=1.20.5")
    boolean isClosed(Object target);

    @FieldSetter(name = "closed", activeIf = "min_version=1.20.5")
    void setClosed(Object target, boolean closed);

}
