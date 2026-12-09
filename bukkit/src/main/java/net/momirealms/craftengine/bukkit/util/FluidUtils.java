package net.momirealms.craftengine.bukkit.util;

import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.core.world.FluidCollisionRule;
import net.momirealms.craftengine.proxy.minecraft.world.level.material.FluidsProxy;
import org.bukkit.FluidCollisionMode;

public final class FluidUtils {
    private FluidUtils() {}

    public static boolean isWater(Object type) {
        return type == FluidsProxy.WATER || (!VersionHelper.isOrAbove26_4 && type == FluidsProxy.INSTANCE.getFlowingWater());
    }

    public static boolean isLava(Object type) {
        return type == FluidsProxy.LAVA || (!VersionHelper.isOrAbove26_4 && type == FluidsProxy.INSTANCE.getFlowingLava());
    }

    public static FluidCollisionMode toCollisionRule(FluidCollisionRule rule) {
        switch (rule) {
            case NONE -> {
                return FluidCollisionMode.NEVER;
            }
            case ALWAYS -> {
                return FluidCollisionMode.ALWAYS;
            }
            case SOURCE_ONLY -> {
                return FluidCollisionMode.SOURCE_ONLY;
            }
        }
        return FluidCollisionMode.NEVER;
    }
}
