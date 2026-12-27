package net.momirealms.craftengine.proxy.minecraft.commands.arguments;

import com.mojang.brigadier.arguments.ArgumentType;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "net.minecraft.commands.arguments.IntegerArgument", activeIf = "min_version=26.4")
public interface IntegerArgumentProxy {
    IntegerArgumentProxy INSTANCE = ASMProxyFactory.create(IntegerArgumentProxy.class);

    @MethodInvoker(name = "integer", isStatic = true)
    ArgumentType<Integer> integer(int min, int max);
}
