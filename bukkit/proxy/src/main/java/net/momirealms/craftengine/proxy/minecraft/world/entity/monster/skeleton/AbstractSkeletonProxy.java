package net.momirealms.craftengine.proxy.minecraft.world.entity.monster.skeleton;

import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "net.minecraft.world.entity.monster.skeleton.AbstractSkeleton", activeIf = "min_version=1.21.11")
public interface AbstractSkeletonProxy {
    Class<?> CLASS = SparrowClass.find("net.minecraft.world.entity.monster.skeleton.AbstractSkeleton");
}
