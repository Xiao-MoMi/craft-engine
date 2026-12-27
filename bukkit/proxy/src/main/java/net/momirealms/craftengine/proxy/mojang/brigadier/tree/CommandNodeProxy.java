package net.momirealms.craftengine.proxy.mojang.brigadier.tree;

import com.mojang.brigadier.tree.CommandNode;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(clazz = CommandNode.class)
public interface CommandNodeProxy {
    CommandNodeProxy INSTANCE = ASMProxyFactory.create(CommandNodeProxy.class);

    @MethodInvoker(name = "removeCommand")
    void removeCommand(CommandNode<?> target, String name);
}
