package net.momirealms.craftengine.proxy.minecraft.server;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "net.minecraft.server.Services")
public interface ServicesProxy {
    ServicesProxy INSTANCE = ASMProxyFactory.create(ServicesProxy.class);

    @MethodInvoker(name = "profileResolver", activeIf = "min_version=1.21.9")
    Object profileResolver(Object target);
}
