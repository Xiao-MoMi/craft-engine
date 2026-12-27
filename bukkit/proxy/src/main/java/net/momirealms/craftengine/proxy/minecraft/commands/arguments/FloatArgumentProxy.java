package net.momirealms.craftengine.proxy.minecraft.commands.arguments;

import com.mojang.brigadier.arguments.ArgumentType;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "net.minecraft.commands.arguments.FloatArgument", activeIf = "min_version=26.4")
public interface FloatArgumentProxy {
    FloatArgumentProxy INSTANCE = ASMProxyFactory.create(FloatArgumentProxy.class);

    @MethodInvoker(name = "floatArg", isStatic = true)
    ArgumentType<Float> floatArg(float min, float max);
}
