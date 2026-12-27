package net.momirealms.craftengine.proxy.minecraft.commands.arguments;

import com.mojang.brigadier.arguments.ArgumentType;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "net.minecraft.commands.arguments.EntityArgument")
public interface EntityArgumentProxy {
    EntityArgumentProxy INSTANCE = ASMProxyFactory.create(EntityArgumentProxy.class);

    @MethodInvoker(name = "player", isStatic = true, activeIf = "max_version=26.3")
    ArgumentType<?> player();

    @MethodInvoker(name = "player", isStatic = true, activeIf = "min_version=26.4")
    ArgumentType<?> player$1();

    @MethodInvoker(name = "players", isStatic = true, activeIf = "max_version=26.3")
    ArgumentType<?> players();

    @MethodInvoker(name = "players", isStatic = true, activeIf = "min_version=26.4")
    ArgumentType<?> players$1();

    @MethodInvoker(name = "entities", isStatic = true, activeIf = "max_version=26.3")
    ArgumentType<?> entities();

    @MethodInvoker(name = "entities", isStatic = true, activeIf = "min_version=26.4")
    ArgumentType<?> entities$1();
}
