package net.momirealms.craftengine.proxy.minecraft.world.entity;

import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldGetter;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldSetter;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "net.minecraft.world.entity.ExperienceOrb")
public interface ExperienceOrbProxy {
    ExperienceOrbProxy INSTANCE = ASMProxyFactory.create(ExperienceOrbProxy.class);
    Class<?> CLASS = SparrowClass.find("net.minecraft.world.entity.ExperienceOrb");

    @FieldGetter(name = "count")
    int getCount(Object target);

    @FieldSetter(name = "count")
    void setCount(Object target, int count);
}
