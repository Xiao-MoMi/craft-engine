package net.momirealms.craftengine.proxy.minecraft.commands.arguments;

import com.mojang.brigadier.arguments.ArgumentType;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "net.minecraft.commands.arguments.StringArgument", activeIf = "min_version=26.4")
public interface StringArgumentProxy {
    StringArgumentProxy INSTANCE = ASMProxyFactory.create(StringArgumentProxy.class);

    @MethodInvoker(name = "word", isStatic = true)
    ArgumentType<String> word();

    @MethodInvoker(name = "string", isStatic = true)
    ArgumentType<String> string();

    @MethodInvoker(name = "greedyString", isStatic = true)
    ArgumentType<String> greedyString();
}
