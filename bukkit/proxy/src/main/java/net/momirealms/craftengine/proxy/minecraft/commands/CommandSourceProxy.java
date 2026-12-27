package net.momirealms.craftengine.proxy.minecraft.commands;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "net.minecraft.commands.CommandSource")
public interface CommandSourceProxy {
    CommandSourceProxy INSTANCE = ASMProxyFactory.create(CommandSourceProxy.class);

    @MethodInvoker(name = "shouldInformAdmins")
    boolean shouldInformAdmins(Object target);
}
