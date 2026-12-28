package net.momirealms.craftengine.proxy.minecraft.commands;

import net.momirealms.craftengine.proxy.minecraft.network.chat.ComponentProxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

@ReflectionProxy(name = "net.minecraft.commands.CommandSource")
public interface CommandSourceProxy {
    CommandSourceProxy INSTANCE = ASMProxyFactory.create(CommandSourceProxy.class);

    @MethodInvoker(name = "sendSystemMessage")
    void sendSystemMessage(Object target, @Type(clazz = ComponentProxy.class) Object message);

    @MethodInvoker(name = "shouldInformAdmins")
    boolean shouldInformAdmins(Object target);
}
