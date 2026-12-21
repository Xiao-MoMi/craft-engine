package net.momirealms.craftengine.proxy.minecraft.world.level.block.piston;

import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

import java.util.List;

@ReflectionProxy(name = "net.minecraft.world.level.block.piston.PistonStructureResolver")
public interface PistonStructureResolverProxy {
    Class<?> CLASS = SparrowClass.find("net.minecraft.world.level.block.piston.PistonStructureResolver");
    PistonStructureResolverProxy INSTANCE = ASMProxyFactory.create(PistonStructureResolverProxy.class);

    @MethodInvoker(name = "resolve")
    boolean resolve(Object target);

    @MethodInvoker(name = "getToPush")
    List<Object> getToPush(Object target);

    @MethodInvoker(name = "getToDestroy")
    List<Object> getToDestroy(Object target);
}
