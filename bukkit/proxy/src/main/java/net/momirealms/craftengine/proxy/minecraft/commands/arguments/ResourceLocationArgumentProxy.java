package net.momirealms.craftengine.proxy.minecraft.commands.arguments;

import com.mojang.brigadier.arguments.ArgumentType;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "net.minecraft.commands.arguments.ResourceLocationArgument", activeIf = "max_version=1.21.10")
public interface ResourceLocationArgumentProxy {
    ResourceLocationArgumentProxy INSTANCE = ASMProxyFactory.create(ResourceLocationArgumentProxy.class);

    @MethodInvoker(name = "id", isStatic = true)
    ArgumentType<?> id();
}
