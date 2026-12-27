package net.momirealms.craftengine.proxy.minecraft.commands;

import com.mojang.brigadier.CommandDispatcher;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.ConstructorInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "net.minecraft.commands.Commands", activeIf = "!has_patch=paper || max_version=1.20.5")
public interface CommandsProxy {
    CommandsProxy INSTANCE = ASMProxyFactory.create(CommandsProxy.class);

    @ConstructorInvoker(activeIf = "max_version=26.3")
    Object newInstance();

    @ConstructorInvoker(activeIf = "min_version=26.4")
    Object newInstance(CommandDispatcher<Object> dispatcher);

    @MethodInvoker(name = "getDispatcher", activeIf = "max_version=26.3")
    CommandDispatcher<Object> getDispatcher(Object target);

    @MethodInvoker(name = "parseBox", activeIf = "min_version=26.4")
    Object parseBox(Object target);

    @MethodInvoker(name = "suggestionBox", activeIf = "min_version=26.4")
    Object suggestionBox(Object target);
}
