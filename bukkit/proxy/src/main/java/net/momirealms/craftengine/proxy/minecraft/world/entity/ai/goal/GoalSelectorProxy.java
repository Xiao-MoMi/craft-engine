package net.momirealms.craftengine.proxy.minecraft.world.entity.ai.goal;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldGetter;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

import java.util.Map;
import java.util.Set;

@ReflectionProxy(name = "net.minecraft.world.entity.ai.goal.GoalSelector")
public interface GoalSelectorProxy {
    GoalSelectorProxy INSTANCE = ASMProxyFactory.create(GoalSelectorProxy.class);

    @FieldGetter(name = "lockedFlags")
    Map<?, ?> getLockedFlags(Object selector);

    @MethodInvoker(name = "getAvailableGoals")
    Set<Object> getAvailableGoals(Object selector);

    @MethodInvoker(name = "addGoal")
    void addGoal(Object selector, int priority, @Type(clazz = GoalProxy.class) Object goal);
}
