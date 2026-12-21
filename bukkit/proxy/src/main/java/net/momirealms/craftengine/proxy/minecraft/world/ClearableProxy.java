package net.momirealms.craftengine.proxy.minecraft.world;

import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "net.minecraft.world.Clearable")
public interface ClearableProxy {

    @MethodInvoker(name = "clearContent")
    void clearContent(Object target);
}
