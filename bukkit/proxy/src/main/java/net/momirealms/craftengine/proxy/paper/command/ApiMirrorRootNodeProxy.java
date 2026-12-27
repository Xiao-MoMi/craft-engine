package net.momirealms.craftengine.proxy.paper.command;

import com.mojang.brigadier.CommandDispatcher;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "io.papermc.paper.command.brigadier.ApiMirrorRootNode", activeIf = "has_patch=paper && min_version=1.20.6")
public interface ApiMirrorRootNodeProxy {
    ApiMirrorRootNodeProxy INSTANCE = ASMProxyFactory.create(ApiMirrorRootNodeProxy.class);

    @MethodInvoker(name = "getDispatcher")
    CommandDispatcher<Object> getDispatcher(Object target);
}
