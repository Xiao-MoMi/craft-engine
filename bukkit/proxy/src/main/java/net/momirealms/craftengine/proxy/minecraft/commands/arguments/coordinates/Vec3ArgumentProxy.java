package net.momirealms.craftengine.proxy.minecraft.commands.arguments.coordinates;

import com.mojang.brigadier.arguments.ArgumentType;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "net.minecraft.commands.arguments.coordinates.Vec3Argument")
public interface Vec3ArgumentProxy {
    Vec3ArgumentProxy INSTANCE = ASMProxyFactory.create(Vec3ArgumentProxy.class);

    @MethodInvoker(name = "vec3", isStatic = true, activeIf = "max_version=26.3")
    ArgumentType<?> vec3(boolean centerCorrect);

    @MethodInvoker(name = "vec3", isStatic = true, activeIf = "min_version=26.4")
    ArgumentType<?> vec3$1(boolean centerCorrect);
}
