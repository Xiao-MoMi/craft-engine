package net.momirealms.craftengine.bukkit.block.behavior;

import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.DirectionUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviorFactory;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.block.property.type.SingleBlockHalf;
import net.momirealms.craftengine.core.block.property.type.StairsShape;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelAccessorProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.StairBlockProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.StateHolderProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.material.FluidStateProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.material.FluidsProxy;
import org.jetbrains.annotations.Nullable;

@SuppressWarnings("DuplicatedCode")
public final class StairsBlockBehavior extends WaterloggedBlockBehavior {
    public static final BlockBehaviorFactory<StairsBlockBehavior> FACTORY = new Factory();
    public final Property<Direction> facingProperty;
    public final Property<SingleBlockHalf> halfProperty;
    public final Property<StairsShape> shapeProperty;

    private StairsBlockBehavior(BlockDefinition block,
                                Property<Direction> facing,
                                Property<SingleBlockHalf> half,
                                Property<StairsShape> shape,
                                Property<Boolean> waterloggedProperty) {
        super(block, waterloggedProperty);
        this.facingProperty = facing;
        this.halfProperty = half;
        this.shapeProperty = shape;
    }

    @Override
    public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        Direction clickedFace = context.getClickedFace();
        BlockPos clickedPos = context.getClickedPos();
        ImmutableBlockState blockState = state.owner().value().defaultState()
                .with(this.facingProperty, context.getHorizontalDirection())
                .with(this.halfProperty, clickedFace != Direction.DOWN && (clickedFace == Direction.UP || !(context.getClickedLocation().y - clickedPos.y() > 0.5)) ? SingleBlockHalf.BOTTOM : SingleBlockHalf.TOP);
        if (super.waterloggedProperty != null) {
            Object fluidState = BlockGetterProxy.INSTANCE.getFluidState(context.getLevel().minecraftWorld(), LocationUtils.toBlockPos(clickedPos));
            blockState = blockState.with(this.waterloggedProperty, FluidStateProxy.INSTANCE.getType(fluidState) == FluidsProxy.WATER);
        }
        return blockState.with(this.shapeProperty, this.getStairsShape(blockState, context.getLevel().minecraftWorld(), clickedPos));
    }

    @Override
    public Object updateShape(Object thisBlock, Object[] args) {
        Object level = args[updateShape$level];
        Object blockPos = args[updateShape$blockPos];
        Object blockState = args[0];
        ImmutableBlockState customState = BlockStateUtils.getNullableCustomBlockState(blockState);
        if (customState == null) {
            return blockState;
        }
        if (super.waterloggedProperty != null && customState.get(this.waterloggedProperty)) {
            LevelAccessorProxy.INSTANCE.scheduleTick$1(args[updateShape$level], args[updateShape$blockPos], FluidsProxy.WATER, 5);
        }
        Direction direction = DirectionUtils.fromNMSDirection(VersionHelper.isOrAbove1_21_2 ? args[4] : args[1]);
        if (!direction.axis().isHorizontal()) {
            return blockState;
        }
        StairsShape shape = this.getStairsShape(customState, level, LocationUtils.fromBlockPos(blockPos));
        return customState.with(this.shapeProperty, shape).customBlockState().minecraftState();
    }

    private StairsShape getStairsShape(ImmutableBlockState state, Object level, BlockPos pos) {
        Direction facing = state.get(this.facingProperty);
        SingleBlockHalf half = state.get(this.halfProperty);
        Direction front = this.getStairFacing(level, pos.relative(facing), half);
        if (front != null && front.axis() != facing.axis()
                && this.getStairFacing(level, pos.relative(front.opposite()), half) != facing) {
            return front == facing.counterClockWise() ? StairsShape.OUTER_LEFT : StairsShape.OUTER_RIGHT;
        }

        Direction back = this.getStairFacing(level, pos.relative(facing.opposite()), half);
        if (back != null && back.axis() != facing.axis()
                && this.getStairFacing(level, pos.relative(back), half) != facing) {
            return back == facing.counterClockWise() ? StairsShape.INNER_LEFT : StairsShape.INNER_RIGHT;
        }
        return StairsShape.STRAIGHT;
    }

    @Nullable
    private Direction getStairFacing(Object level, BlockPos pos, SingleBlockHalf half) {
        Object state = BlockGetterProxy.INSTANCE.getBlockState(level, LocationUtils.toBlockPos(pos));
        ImmutableBlockState customState = BlockStateUtils.getNullableCustomBlockState(state);
        if (customState != null) {
            StairsBlockBehavior stairs = customState.behavior().getFirst(StairsBlockBehavior.class);
            if (stairs == null || customState.get(stairs.halfProperty) != half) {
                return null;
            }
            return customState.get(stairs.facingProperty);
        }

        if (!StairBlockProxy.CLASS.isInstance(BlockStateUtils.getBlockOwner(state))) {
            return null;
        }
        Object nativeHalf = StateHolderProxy.INSTANCE.getValue(state, StairBlockProxy.HALF);
        SingleBlockHalf neighborHalf = nativeHalf == StairBlockProxy.TOP_HALF ? SingleBlockHalf.TOP : SingleBlockHalf.BOTTOM;
        if (neighborHalf != half) {
            return null;
        }
        return DirectionUtils.fromNMSDirection(StateHolderProxy.INSTANCE.getValue(state, StairBlockProxy.FACING));
    }

    private static class Factory implements BlockBehaviorFactory<StairsBlockBehavior> {

        @Override
        public StairsBlockBehavior create(BlockDefinition block, ConfigSection section) {
            return new StairsBlockBehavior(
                    block,
                    BlockBehaviorFactory.getProperty(section.path(), block, "facing", Direction.class),
                    BlockBehaviorFactory.getProperty(section.path(), block, "half", SingleBlockHalf.class),
                    BlockBehaviorFactory.getProperty(section.path(), block, "shape", StairsShape.class),
                    BlockBehaviorFactory.getOptionalProperty(block, "waterlogged", Boolean.class)
            );
        }
    }
}
