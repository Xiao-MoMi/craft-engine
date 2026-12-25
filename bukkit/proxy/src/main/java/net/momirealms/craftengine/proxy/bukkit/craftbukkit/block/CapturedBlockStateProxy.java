package net.momirealms.craftengine.proxy.bukkit.craftbukkit.block;

import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "org.bukkit.craftbukkit.block.CapturedBlockState", activeIf = "!has_patch=paper || max_version=1.21.4")
public interface CapturedBlockStateProxy {
    CapturedBlockStateProxy INSTANCE = ASMProxyFactory.create(CapturedBlockStateProxy.class);
    Class<?> CLASS = SparrowClass.find("org.bukkit.craftbukkit.block.CapturedBlockState");

    @MethodInvoker(name = "updatedTree", activeIf = "min_version=1.20.4", optional = true)
    default void updatedTree(Object target) {
        CraftBlockStateProxy.INSTANCE.update(target, true);
    }
}
