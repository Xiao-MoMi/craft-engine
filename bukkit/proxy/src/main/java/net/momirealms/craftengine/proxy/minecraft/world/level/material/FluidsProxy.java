package net.momirealms.craftengine.proxy.minecraft.world.level.material;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldGetter;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "net.minecraft.world.level.material.Fluids")
public interface FluidsProxy {
    FluidsProxy INSTANCE = ASMProxyFactory.create(FluidsProxy.class);
    Object EMPTY = INSTANCE.getEmpty();
    Object WATER = INSTANCE.getWater();
    Object LAVA = INSTANCE.getLava();
    Object EMPTY$defaultState = FluidProxy.INSTANCE.getDefaultFluidState(EMPTY);
    Object WATER$defaultState = FluidProxy.INSTANCE.getDefaultFluidState(WATER);
    Object LAVA$defaultState = FluidProxy.INSTANCE.getDefaultFluidState(LAVA);

    @FieldGetter(name = "EMPTY", isStatic = true)
    Object getEmpty();

    @FieldGetter(name = "FLOWING_WATER", isStatic = true, activeIf = "max_version=26.3")
    Object getFlowingWater();

    @FieldGetter(name = "WATER", isStatic = true)
    Object getWater();

    @FieldGetter(name = "FLOWING_LAVA", isStatic = true, activeIf = "max_version=26.3")
    Object getFlowingLava();

    @FieldGetter(name = "LAVA", isStatic = true)
    Object getLava();
}
