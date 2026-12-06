package net.momirealms.craftengine.proxy.minecraft.world.entity;

import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldGetter;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

@ReflectionProxy(name = "net.minecraft.world.entity.EntityType")
public interface EntityTypeProxy {
    EntityTypeProxy INSTANCE = ASMProxyFactory.create(EntityTypeProxy.class);
    Class<?> CLASS = SparrowClass.find("net.minecraft.world.entity.EntityType");

    @FieldGetter(name = "dimensions")
    Object getDimensions(Object target);

    @MethodInvoker(name = "getHeight")
    float getHeight(Object target);

    @FieldGetter(name = "builtInRegistryHolder")
    Object getBuiltInRegistryHolder(Object target);

    @ReflectionProxy(name = "net.minecraft.world.entity.EntityType$EntityFactory")
    interface EntityFactoryProxy {
        EntityFactoryProxy INSTANCE = ASMProxyFactory.create(EntityFactoryProxy.class);
        Class<?> CLASS = SparrowClass.find("net.minecraft.world.entity.EntityType$EntityFactory");

        @MethodInvoker(name = "create")
        Object create(Object target, @Type(clazz = EntityTypeProxy.class) Object type, @Type(clazz = LevelProxy.class) Object level);
    }
}
