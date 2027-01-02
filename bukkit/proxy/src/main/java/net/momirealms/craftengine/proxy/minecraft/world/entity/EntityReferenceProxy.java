package net.momirealms.craftengine.proxy.minecraft.world.entity;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

import java.util.UUID;

@ReflectionProxy(name = "net.minecraft.world.entity.EntityReference", activeIf = "min_version=1.21.5")
public interface EntityReferenceProxy {
    EntityReferenceProxy INSTANCE = ASMProxyFactory.create(EntityReferenceProxy.class);

    @MethodInvoker(name = "getUUID")
    UUID getUUID(Object target);
}
