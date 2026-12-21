package net.momirealms.craftengine.proxy.minecraft.world.entity.ai.attributes;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "net.minecraft.world.entity.ai.attributes.Attribute")
public interface AttributeProxy {
    AttributeProxy INSTANCE = ASMProxyFactory.create(AttributeProxy.class);

    @MethodInvoker(name = "sanitizeValue")
    double sanitizeValue(Object target, double value);
}
