package net.momirealms.craftengine.proxy.bukkit.craftbukkit.block;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "org.bukkit.craftbukkit.block.CraftBlockState")
public interface CraftBlockStateProxy {
    CraftBlockStateProxy INSTANCE = ASMProxyFactory.create(CraftBlockStateProxy.class);

    @MethodInvoker(name = "getHandle")
    Object getHandle(Object target);

    @MethodInvoker(name = "getFlags", activeIf = "has_patch=paper && min_version=1.21.5")
    int getFlags(Object target);

    @MethodInvoker(name = "place", activeIf = "has_patch=paper && min_version=1.21.5")
    boolean place(Object target, int flags);

    @MethodInvoker(name = "update", activeIf = "!has_patch=paper || max_version=1.21.4")
    boolean update(Object target, boolean force);
}
