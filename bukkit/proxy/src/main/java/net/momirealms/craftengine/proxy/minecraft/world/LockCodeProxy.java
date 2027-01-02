package net.momirealms.craftengine.proxy.minecraft.world;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldGetter;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "net.minecraft.world.LockCode")
public interface LockCodeProxy {
    LockCodeProxy INSTANCE = ASMProxyFactory.create(LockCodeProxy.class);
    Object NO_LOCK = INSTANCE.getNoLock();

    @FieldGetter(name = "NO_LOCK", isStatic = true)
    Object getNoLock();
}
