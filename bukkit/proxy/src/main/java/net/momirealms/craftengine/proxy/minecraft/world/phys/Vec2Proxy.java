package net.momirealms.craftengine.proxy.minecraft.world.phys;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldGetter;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "net.minecraft.world.phys.Vec2")
public interface Vec2Proxy {
    Vec2Proxy INSTANCE = ASMProxyFactory.create(Vec2Proxy.class);

    @FieldGetter(name = "x")
    float getX(Object target);

    @FieldGetter(name = "y")
    float getY(Object target);
}
