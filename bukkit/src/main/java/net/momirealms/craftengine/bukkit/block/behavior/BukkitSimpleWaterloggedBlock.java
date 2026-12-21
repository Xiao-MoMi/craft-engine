package net.momirealms.craftengine.bukkit.block.behavior;

import net.momirealms.craftengine.core.block.behavior.SimpleWaterloggedBlock;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.minecraft.world.level.material.FluidProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.material.FluidStateProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.material.FluidsProxy;

public interface BukkitSimpleWaterloggedBlock extends SimpleWaterloggedBlock {

    @Override
    default Object getPickupSound(Object thisBlock, Object[] args) {
        return FluidProxy.INSTANCE.getPickupSound(FluidsProxy.WATER);
    }

    @Override
    default boolean canPlaceLiquid(Object thisBlock, Object[] args) {
        Object liquid = args[VersionHelper.isOrAbove1_20_2 ? 4 : 3];
        return VersionHelper.isOrAbove26_4 ? FluidStateProxy.INSTANCE.isSourceOfType(liquid, FluidsProxy.WATER) : liquid == FluidsProxy.WATER;
    }
}
