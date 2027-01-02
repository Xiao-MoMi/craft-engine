package net.momirealms.craftengine.bukkit.block.behavior;

import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviorFactory;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.block.property.type.VerticalPart;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.ConfigKeys;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.World;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;

import java.util.Optional;

public final class GlowberryLikeBlockBehavior extends BukkitBlockBehavior {
    public static final BlockBehaviorFactory<GlowberryLikeBlockBehavior> FACTORY = new Factory();
    public final Property<VerticalPart> verticalPartProperty;

    private GlowberryLikeBlockBehavior(BlockDefinition block,
                                       Property<VerticalPart> verticalPartProperty) {
        super(block);
        this.verticalPartProperty = verticalPartProperty;
    }

    @Override
    public Object updateShape(Object thisBlock, Object[] args) {
        Optional<ImmutableBlockState> optionalState = BlockStateUtils.getOptionalCustomBlockState(args[0]);
        if (optionalState.isEmpty()) return args[0];
        Object level = args[updateShape$level];
        Object blockPos = args[updateShape$blockPos];

        VerticalPart verticalPart = getVerticalPart(level, blockPos);

        ImmutableBlockState newState = optionalState.get().with(verticalPartProperty, verticalPart);

        return newState.customBlockState().minecraftState();
    }

    @Override
    public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        Object level = context.getLevel().minecraftWorld();
        Object blockPos = LocationUtils.toBlockPos(context.getClickedPos());

        VerticalPart verticalPart = getVerticalPart(level, blockPos);

        return state.with(verticalPartProperty, verticalPart);
    }

    private VerticalPart getVerticalPart(Object level, Object blockPos) {
        boolean sameAbove = isSameBlock(level, LocationUtils.above(blockPos));
        boolean sameBelow = isSameBlock(level, LocationUtils.below(blockPos));

        if (sameAbove && sameBelow) {
            return VerticalPart.MIDDLE;
        }
        if (sameBelow) {
            return VerticalPart.TOP;
        }
        return VerticalPart.BOTTOM;
    }

    private boolean isSameBlock(Object level, Object blockPos) {
        Object nmsState = BlockGetterProxy.INSTANCE.getBlockState(level, blockPos);
        return BlockStateUtils.getOptionalCustomBlockState(nmsState)
                .filter(s -> s.owner().value() == this.blockDefinition)
                .isPresent();
    }

    private static class Factory implements BlockBehaviorFactory<GlowberryLikeBlockBehavior> {

        @Override
        public GlowberryLikeBlockBehavior create(BlockDefinition block, ConfigSection section) {

            return new GlowberryLikeBlockBehavior(
                    block,
                    BlockBehaviorFactory.getProperty(section.path(), block, "verticalPart", VerticalPart.class)
            );
        }
    }
}
