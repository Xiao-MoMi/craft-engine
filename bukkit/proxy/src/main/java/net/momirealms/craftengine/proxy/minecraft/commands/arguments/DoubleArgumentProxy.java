package net.momirealms.craftengine.proxy.minecraft.commands.arguments;

import com.mojang.brigadier.arguments.ArgumentType;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "net.minecraft.commands.arguments.DoubleArgument", activeIf = "min_version=26.4")
public interface DoubleArgumentProxy {
    DoubleArgumentProxy INSTANCE = ASMProxyFactory.create(DoubleArgumentProxy.class);

    @MethodInvoker(name = "doubleArg", isStatic = true)
    ArgumentType<Double> doubleArg(double min, double max);
}
