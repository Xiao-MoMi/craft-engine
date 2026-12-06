package net.momirealms.craftengine.proxy.minecraft.world.entity.ai.goal.target;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.ConstructorInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

@ReflectionProxy(name = "net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal")
public interface HurtByTargetGoalProxy {
    HurtByTargetGoalProxy INSTANCE = ASMProxyFactory.create(HurtByTargetGoalProxy.class);

    @ConstructorInvoker
    Object create(@Type(name = "net.minecraft.world.entity.PathfinderMob") Object mob, Class<?>[] ignored);
}
