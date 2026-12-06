package net.momirealms.craftengine.proxy.bukkit.craftbukkit;

import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.event.entity.CreatureSpawnEvent;

@ReflectionProxy(name = "org.bukkit.craftbukkit.CraftRegionAccessor")
public interface CraftRegionAccessorProxy {
    CraftRegionAccessorProxy INSTANCE = ASMProxyFactory.create(CraftRegionAccessorProxy.class);

    @MethodInvoker(name = "addEntity")
    Entity addEntity(World target, @Type(clazz = EntityProxy.class) Object entity, CreatureSpawnEvent.SpawnReason reason);
}
