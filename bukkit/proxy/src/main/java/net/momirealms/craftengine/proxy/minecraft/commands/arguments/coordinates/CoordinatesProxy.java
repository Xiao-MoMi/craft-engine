package net.momirealms.craftengine.proxy.minecraft.commands.arguments.coordinates;

import net.momirealms.craftengine.proxy.minecraft.commands.CommandSourceStackProxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

@ReflectionProxy(name = "net.minecraft.commands.arguments.coordinates.Coordinates")
public interface CoordinatesProxy {
    CoordinatesProxy INSTANCE = ASMProxyFactory.create(CoordinatesProxy.class);

    @MethodInvoker(name = "getPosition")
    Object getPosition(Object target, @Type(clazz = CommandSourceStackProxy.class) Object source);
}
