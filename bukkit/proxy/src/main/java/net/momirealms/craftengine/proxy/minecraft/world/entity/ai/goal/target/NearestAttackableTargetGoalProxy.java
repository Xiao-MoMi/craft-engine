package net.momirealms.craftengine.proxy.minecraft.world.entity.ai.goal.target;

import net.momirealms.craftengine.proxy.minecraft.world.entity.MobProxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.ConstructorInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

import java.util.function.Predicate;

@ReflectionProxy(name = "net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal")
public interface NearestAttackableTargetGoalProxy {
    NearestAttackableTargetGoalProxy INSTANCE = ASMProxyFactory.create(NearestAttackableTargetGoalProxy.class);

    @ConstructorInvoker(activeIf = "max_version=1.21.1")
    Object createLegacy(@Type(clazz = MobProxy.class) Object mob, Class<?> type, int interval, boolean mustSee, boolean mustReach, Predicate<?> selector);

    @ConstructorInvoker(activeIf = "min_version=1.21.2")
    Object create(@Type(clazz = MobProxy.class) Object mob, Class<?> type, int interval, boolean mustSee, boolean mustReach, @Type(name = "net.minecraft.world.entity.ai.targeting.TargetingConditions$Selector") Object selector);
}
