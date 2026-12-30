package net.momirealms.craftengine.proxy.minecraft.world.level;

import net.momirealms.craftengine.proxy.minecraft.core.BlockPosProxy;
import net.momirealms.craftengine.proxy.minecraft.core.DirectionProxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

@ReflectionProxy(name = "net.minecraft.world.level.SignalGetter")
public interface SignalGetterProxy extends BlockGetterProxy {
    SignalGetterProxy INSTANCE = ASMProxyFactory.create(SignalGetterProxy.class);

    @MethodInvoker(name = "getDirectSignal")
    int getDirectSignal(Object target, @Type(clazz = BlockPosProxy.class) Object pos, @Type(clazz = DirectionProxy.class) Object direction);

    @MethodInvoker(name = "getDirectSignalTo")
    int getDirectSignalTo(Object target, @Type(clazz = BlockPosProxy.class) Object pos);

    @MethodInvoker(name = "hasSignal")
    boolean hasSignal(Object target, @Type(clazz = BlockPosProxy.class) Object pos, @Type(clazz = DirectionProxy.class) Object direction);

    @MethodInvoker(name = "getSignal")
    int getSignal(Object target, @Type(clazz = BlockPosProxy.class) Object pos, @Type(clazz = DirectionProxy.class) Object direction);

    @MethodInvoker(name = "getControlInputSignal")
    int getControlInputSignal(Object target, @Type(clazz = BlockPosProxy.class) Object pos, @Type(clazz = DirectionProxy.class) Object direction, boolean diodesOnly);

    @MethodInvoker(name = "hasNeighborSignal")
    boolean hasNeighborSignal(Object target, @Type(clazz = BlockPosProxy.class) Object pos);

    @MethodInvoker(name = "getBestNeighborSignal")
    int getBestNeighborSignal(Object target, @Type(clazz = BlockPosProxy.class) Object pos);

    @MethodInvoker(name = "getBestOwnOrNeighbourSignal", activeIf = "min_version=26.2")
    int getBestOwnOrNeighbourSignal(Object target, @Type(clazz = BlockPosProxy.class) Object pos);
}
