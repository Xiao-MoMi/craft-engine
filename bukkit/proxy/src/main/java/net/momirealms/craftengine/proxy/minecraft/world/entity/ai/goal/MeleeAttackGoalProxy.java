package net.momirealms.craftengine.proxy.minecraft.world.entity.ai.goal;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.ConstructorInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

@ReflectionProxy(name = "net.minecraft.world.entity.ai.goal.MeleeAttackGoal")
public interface MeleeAttackGoalProxy {
    MeleeAttackGoalProxy INSTANCE = ASMProxyFactory.create(MeleeAttackGoalProxy.class);

    @ConstructorInvoker
    Object create(@Type(name = "net.minecraft.world.entity.PathfinderMob") Object mob, double speed, boolean followWithoutSight);
}
