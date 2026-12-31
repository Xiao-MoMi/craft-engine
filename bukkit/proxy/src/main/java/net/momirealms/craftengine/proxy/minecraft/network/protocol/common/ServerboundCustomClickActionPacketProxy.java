package net.momirealms.craftengine.proxy.minecraft.network.protocol.common;

import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

import java.util.Optional;

@ReflectionProxy(name = "net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket", activeIf = "min_version=1.21.6")
public interface ServerboundCustomClickActionPacketProxy {
    ServerboundCustomClickActionPacketProxy INSTANCE = ASMProxyFactory.create(ServerboundCustomClickActionPacketProxy.class);
    Class<?> CLASS = SparrowClass.find("net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket");

    @MethodInvoker(name = "id", activeIf = "min_version=1.21.6")
    Object id(Object target);

    @MethodInvoker(name = "payload", activeIf = "min_version=1.21.6")
    Optional<Object> payload(Object target);
}
