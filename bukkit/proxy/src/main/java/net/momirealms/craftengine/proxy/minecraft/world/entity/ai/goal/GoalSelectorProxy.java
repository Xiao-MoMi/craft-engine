package net.momirealms.craftengine.proxy.minecraft.world.entity.ai.goal;

import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldSetter;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

import java.util.Set;

@ReflectionProxy(name = "net.minecraft.world.entity.ai.goal.GoalSelector")
public interface GoalSelectorProxy {
    GoalSelectorProxy INSTANCE = ASMProxyFactory.create(GoalSelectorProxy.class);
    Class<?> CLASS = SparrowClass.find("net.minecraft.world.entity.ai.goal.GoalSelector");

    @MethodInvoker(name = "getAvailableGoals")
    Set<Object> getAvailableGoals(Object selector);

    @FieldSetter(name = "availableGoals")
    void setAvailableGoals(Object selector, Set<Object> goals);
}
