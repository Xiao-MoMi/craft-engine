package net.momirealms.craftengine.proxy.minecraft.world.level.block;

import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.properties.PropertyProxy;
import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldGetter;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "net.minecraft.world.level.block.StairBlock")
public interface StairBlockProxy extends BlockProxy {
    StairBlockProxy INSTANCE = ASMProxyFactory.create(StairBlockProxy.class);
    Class<?> CLASS = SparrowClass.find("net.minecraft.world.level.block.StairBlock");
    Object FACING = INSTANCE.getFacingProperty();
    Object HALF = INSTANCE.getHalfProperty();
    Object TOP_HALF = PropertyProxy.INSTANCE.getValue(HALF, "top").orElseThrow();
    Object SHAPE = INSTANCE.getShapeProperty();

    @FieldGetter(name = "FACING", isStatic = true)
    Object getFacingProperty();

    @FieldGetter(name = "HALF", isStatic = true)
    Object getHalfProperty();

    @FieldGetter(name = "SHAPE", isStatic = true)
    Object getShapeProperty();
}
