package net.momirealms.craftengine.proxy.minecraft.world.entity.ai.goal;

import net.momirealms.craftengine.proxy.minecraft.world.entity.MobProxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.ConstructorInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldGetter;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

@ReflectionProxy(name = "net.minecraft.world.entity.ai.goal.LookAtPlayerGoal")
public interface LookAtPlayerGoalProxy {
    LookAtPlayerGoalProxy INSTANCE = ASMProxyFactory.create(LookAtPlayerGoalProxy.class);

    @ConstructorInvoker
    Object create(@Type(clazz = MobProxy.class) Object mob, Class<?> type, float range, float probability);

    @FieldGetter(name = "lookAtContext")
    Object getLookAtContext(Object goal);
}
