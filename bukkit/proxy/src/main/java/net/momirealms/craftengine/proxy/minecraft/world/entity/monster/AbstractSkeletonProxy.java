package net.momirealms.craftengine.proxy.minecraft.world.entity.monster;

import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "net.minecraft.world.entity.monster.AbstractSkeleton", activeIf = "max_version=1.21.10")
public interface AbstractSkeletonProxy {
    Class<?> CLASS = SparrowClass.find("net.minecraft.world.entity.monster.AbstractSkeleton");
}
