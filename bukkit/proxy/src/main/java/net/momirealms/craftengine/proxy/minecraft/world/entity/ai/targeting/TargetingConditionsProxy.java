package net.momirealms.craftengine.proxy.minecraft.world.entity.ai.targeting;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

import java.util.function.Predicate;

@ReflectionProxy(name = "net.minecraft.world.entity.ai.targeting.TargetingConditions")
public interface TargetingConditionsProxy {
    TargetingConditionsProxy INSTANCE = ASMProxyFactory.create(TargetingConditionsProxy.class);

    @MethodInvoker(name = "selector", activeIf = "max_version=1.21.1")
    Object selectorLegacy(Object conditions, Predicate<?> selector);

    @MethodInvoker(name = "selector", activeIf = "min_version=1.21.2")
    Object selector(Object conditions, @Type(name = "net.minecraft.world.entity.ai.targeting.TargetingConditions$Selector") Object selector);
}
