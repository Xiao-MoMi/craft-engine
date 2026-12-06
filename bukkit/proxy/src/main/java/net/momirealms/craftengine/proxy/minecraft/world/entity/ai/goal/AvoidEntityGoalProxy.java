package net.momirealms.craftengine.proxy.minecraft.world.entity.ai.goal;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.ConstructorInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

import java.util.function.Predicate;

@ReflectionProxy(name = "net.minecraft.world.entity.ai.goal.AvoidEntityGoal")
public interface AvoidEntityGoalProxy {
    AvoidEntityGoalProxy INSTANCE = ASMProxyFactory.create(AvoidEntityGoalProxy.class);

    @ConstructorInvoker
    Object create(@Type(name = "net.minecraft.world.entity.PathfinderMob") Object mob, Class<?> type, Predicate<?> filter, float range, double speed, double sprintSpeed, Predicate<?> allowed);
}
