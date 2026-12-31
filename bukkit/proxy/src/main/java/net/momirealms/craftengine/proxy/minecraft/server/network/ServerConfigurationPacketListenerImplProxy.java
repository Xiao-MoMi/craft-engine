package net.momirealms.craftengine.proxy.minecraft.server.network;

import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "net.minecraft.server.network.ServerConfigurationPacketListenerImpl", activeIf = "min_version=1.20.2")
public interface ServerConfigurationPacketListenerImplProxy {
    ServerConfigurationPacketListenerImplProxy INSTANCE = ASMProxyFactory.create(ServerConfigurationPacketListenerImplProxy.class);
    Class<?> CLASS = SparrowClass.find("net.minecraft.server.network.ServerConfigurationPacketListenerImpl");

    @MethodInvoker(name = "returnToWorld")
    void returnToWorld(Object target);
}
