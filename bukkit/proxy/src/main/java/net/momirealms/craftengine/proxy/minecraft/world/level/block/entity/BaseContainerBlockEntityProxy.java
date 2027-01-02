package net.momirealms.craftengine.proxy.minecraft.world.level.block.entity;

import net.momirealms.craftengine.proxy.minecraft.world.LockCodeProxy;
import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldGetter;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "net.minecraft.world.level.block.entity.BaseContainerBlockEntity")
public interface BaseContainerBlockEntityProxy {
    BaseContainerBlockEntityProxy INSTANCE = ASMProxyFactory.create(BaseContainerBlockEntityProxy.class);
    Class<?> CLASS = SparrowClass.find("net.minecraft.world.level.block.entity.BaseContainerBlockEntity");

    static boolean isLocked(Object container) {
        return CLASS.isInstance(container) && INSTANCE.hasLock(container);
    }

    @MethodInvoker(name = "isLocked", activeIf = "min_version=1.21.9")
    default boolean hasLock(Object target) {
        return !LockCodeProxy.NO_LOCK.equals(this.getLockKey(target));
    }

    @FieldGetter(name = "lockKey", activeIf = "max_version=1.21.8")
    Object getLockKey(Object target);

    @MethodInvoker(name = "getItem", activeIf = "min_version=1.20.5")
    Object getItem(Object target, int slot);
}
