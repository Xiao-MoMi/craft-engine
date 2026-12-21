package net.momirealms.craftengine.proxy.minecraft.world.entity;

import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "net.minecraft.world.entity.EntitySpawnReason", activeIf = "min_version=1.21.2")
public interface EntitySpawnReasonProxy {
    Class<?> CLASS = SparrowClass.find("net.minecraft.world.entity.EntitySpawnReason");
}
