package net.momirealms.craftengine.proxy.minecraft.network.protocol.common;

import net.momirealms.craftengine.proxy.minecraft.network.protocol.PacketProxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldGetter;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "net.minecraft.network.protocol.common.ClientboundClearDialogPacket", activeIf = "min_version=1.21.6")
public interface ClientboundClearDialogPacketProxy extends PacketProxy {
    ClientboundClearDialogPacketProxy INSTANCE = ASMProxyFactory.create(ClientboundClearDialogPacketProxy.class);
    Object PACKET = INSTANCE != null ? INSTANCE.getInstance() : null;

    @FieldGetter(name = "INSTANCE", isStatic = true, activeIf = "min_version=1.21.6")
    Object getInstance();
}
