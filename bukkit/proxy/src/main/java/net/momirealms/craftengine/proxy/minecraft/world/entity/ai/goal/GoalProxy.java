package net.momirealms.craftengine.proxy.minecraft.world.entity.ai.goal;

import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldGetter;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

import java.util.EnumSet;

@ReflectionProxy(name = "net.minecraft.world.entity.ai.goal.Goal")
public interface GoalProxy {
    GoalProxy INSTANCE = ASMProxyFactory.create(GoalProxy.class);
    Class<?> CLASS = SparrowClass.find("net.minecraft.world.entity.ai.goal.Goal");

    @MethodInvoker(name = "setFlags")
    void setFlags(Object goal, EnumSet<?> flags);

    @MethodInvoker(name = "canUse")
    boolean canUse(Object goal);

    @MethodInvoker(name = "canContinueToUse")
    boolean canContinueToUse(Object goal);

    @MethodInvoker(name = "isInterruptable")
    boolean isInterruptable(Object goal);

    @MethodInvoker(name = "requiresUpdateEveryTick")
    boolean requiresUpdateEveryTick(Object goal);

    @MethodInvoker(name = "start")
    void start(Object goal);

    @MethodInvoker(name = "stop")
    void stop(Object goal);

    @MethodInvoker(name = "tick")
    void tick(Object goal);

    @ReflectionProxy(name = "net.minecraft.world.entity.ai.goal.Goal$Flag")
    interface Flag {
        Flag INSTANCE = ASMProxyFactory.create(Flag.class);

        @FieldGetter(name = "MOVE", isStatic = true)
        Object move();

        @FieldGetter(name = "LOOK", isStatic = true)
        Object look();

        @FieldGetter(name = "JUMP", isStatic = true)
        Object jump();

        @FieldGetter(name = "TARGET", isStatic = true)
        Object target();
    }
}
