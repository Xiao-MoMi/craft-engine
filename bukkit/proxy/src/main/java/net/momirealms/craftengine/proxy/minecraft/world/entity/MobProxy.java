package net.momirealms.craftengine.proxy.minecraft.world.entity;

import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldGetter;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;
import org.bukkit.event.entity.EntityTargetEvent.TargetReason;

@ReflectionProxy(name = "net.minecraft.world.entity.Mob")
public interface MobProxy {
    MobProxy INSTANCE = ASMProxyFactory.create(MobProxy.class);
    Class<?> CLASS = SparrowClass.find("net.minecraft.world.entity.Mob");

    @FieldGetter(name = "goalSelector")
    Object getGoalSelector(Object mob);

    @FieldGetter(name = "targetSelector")
    Object getTargetSelector(Object mob);

    @MethodInvoker(name = "getNavigation")
    Object getNavigation(Object mob);

    @MethodInvoker(name = "getTarget")
    Object getTarget(Object mob);

    @MethodInvoker(name = "setTarget", activeIf = "min_version=1.21.5 && has_patch=paper")
    boolean setTarget(Object mob, @Type(clazz = LivingEntityProxy.class) Object target, TargetReason reason);

    @MethodInvoker(name = "setTarget", activeIf = "max_version=1.21.4 || !has_patch=paper")
    boolean setTarget(Object mob, @Type(clazz = LivingEntityProxy.class) Object target, TargetReason reason, boolean fireEvent);
}
