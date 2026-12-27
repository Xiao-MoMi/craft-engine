package net.momirealms.craftengine.proxy.minecraft.commands.arguments;

import com.mojang.brigadier.arguments.ArgumentType;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "net.minecraft.commands.arguments.IdentifierArgument", activeIf = "min_version=1.21.11")
public interface IdentifierArgumentProxy {
    IdentifierArgumentProxy INSTANCE = ASMProxyFactory.create(IdentifierArgumentProxy.class);

    @MethodInvoker(name = "id", isStatic = true, activeIf = "max_version=26.3")
    ArgumentType<?> id();

    @MethodInvoker(name = "id", isStatic = true, activeIf = "min_version=26.4")
    ArgumentType<?> id$1();
}
