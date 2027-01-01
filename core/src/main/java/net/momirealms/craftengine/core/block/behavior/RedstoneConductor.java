package net.momirealms.craftengine.core.block.behavior;

import net.momirealms.craftengine.core.block.ImmutableBlockState;

@FunctionalInterface
public interface RedstoneConductor {

    boolean isRedstoneConductor(ImmutableBlockState state, Object level, Object pos);
}
