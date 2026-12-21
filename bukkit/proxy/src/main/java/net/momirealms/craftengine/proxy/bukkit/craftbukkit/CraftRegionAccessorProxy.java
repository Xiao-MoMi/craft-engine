package net.momirealms.craftengine.proxy.bukkit.craftbukkit;

import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.event.entity.CreatureSpawnEvent;

import java.util.function.Consumer;

@ReflectionProxy(name = "org.bukkit.craftbukkit.CraftRegionAccessor")
public interface CraftRegionAccessorProxy {
    CraftRegionAccessorProxy INSTANCE = ASMProxyFactory.create(CraftRegionAccessorProxy.class);

    @MethodInvoker(name = "addEntity", activeIf = "min_version=1.20.2")
    Entity addEntity(World target, @Type(clazz = EntityProxy.class) Object entity, CreatureSpawnEvent.SpawnReason reason, Consumer<Entity> initializer, boolean randomizeData);

    @SuppressWarnings("removal")
    @MethodInvoker(name = "addEntity", activeIf = "max_version=1.20.1")
    Entity addEntityLegacy(World target, @Type(clazz = EntityProxy.class) Object entity, CreatureSpawnEvent.SpawnReason reason, org.bukkit.util.Consumer<Entity> initializer, boolean randomizeData);
}
