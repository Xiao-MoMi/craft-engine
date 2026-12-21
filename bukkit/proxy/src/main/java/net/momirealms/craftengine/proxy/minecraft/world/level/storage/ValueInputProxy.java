package net.momirealms.craftengine.proxy.minecraft.world.level.storage;

import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

import java.util.Optional;

@ReflectionProxy(name = "net.minecraft.world.level.storage.ValueInput", activeIf = "min_version=1.21.6")
public interface ValueInputProxy {
    ValueInputProxy INSTANCE = ASMProxyFactory.create(ValueInputProxy.class);
    Class<?> CLASS = SparrowClass.find("net.minecraft.world.level.storage.ValueInput");

    @MethodInvoker(name = "child", activeIf = "min_version=1.21.6")
    Optional<Object> child(Object target, String key);

    @MethodInvoker(name = "getStringOr", activeIf = "min_version=1.21.6")
    String getStringOr(Object target, String key, String fallback);
}
