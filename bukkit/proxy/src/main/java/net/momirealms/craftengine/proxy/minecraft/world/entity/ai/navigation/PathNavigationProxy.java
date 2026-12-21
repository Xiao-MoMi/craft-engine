package net.momirealms.craftengine.proxy.minecraft.world.entity.ai.navigation;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

@ReflectionProxy(name = "net.minecraft.world.entity.ai.navigation.PathNavigation")
public interface PathNavigationProxy {
    PathNavigationProxy INSTANCE = ASMProxyFactory.create(PathNavigationProxy.class);

    @MethodInvoker(name = "createPath")
    Object createPath(Object navigation, double x, double y, double z, int accuracy);

    @MethodInvoker(name = "moveTo")
    boolean moveTo(Object navigation, @Type(name = "net.minecraft.world.level.pathfinder.Path") Object path, double speed);

    @MethodInvoker(name = "isDone")
    boolean isDone(Object navigation);

    @MethodInvoker(name = "stop")
    void stop(Object navigation);
}
