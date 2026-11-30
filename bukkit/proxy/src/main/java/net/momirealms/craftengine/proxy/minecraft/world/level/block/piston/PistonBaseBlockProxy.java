package net.momirealms.craftengine.proxy.minecraft.world.level.block.piston;

import net.momirealms.craftengine.proxy.minecraft.core.BlockPosProxy;
import net.momirealms.craftengine.proxy.minecraft.core.DirectionProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockStateProxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

@ReflectionProxy(name = "net.minecraft.world.level.block.piston.PistonBaseBlock")
public interface PistonBaseBlockProxy {
    PistonBaseBlockProxy INSTANCE = ASMProxyFactory.create(PistonBaseBlockProxy.class);

    @MethodInvoker(name = "isPushable", isStatic = true)
    boolean isPushable(@Type(clazz = BlockStateProxy.class) Object state,
                       @Type(clazz = LevelProxy.class) Object level,
                       @Type(clazz = BlockPosProxy.class) Object pos,
                       @Type(clazz = DirectionProxy.class) Object movementDirection,
                       boolean allowDestroy,
                       @Type(clazz = DirectionProxy.class) Object pistonFacing);
}
