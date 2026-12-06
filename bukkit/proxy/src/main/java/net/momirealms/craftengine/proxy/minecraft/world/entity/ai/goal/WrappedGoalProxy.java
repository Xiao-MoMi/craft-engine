package net.momirealms.craftengine.proxy.minecraft.world.entity.ai.goal;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.ConstructorInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

@ReflectionProxy(name = "net.minecraft.world.entity.ai.goal.WrappedGoal")
public interface WrappedGoalProxy {
    WrappedGoalProxy INSTANCE = ASMProxyFactory.create(WrappedGoalProxy.class);

    @ConstructorInvoker
    Object newInstance(int priority, @Type(clazz = GoalProxy.class) Object goal);

    @MethodInvoker(name = "stop")
    void stop(Object wrappedGoal);
}
