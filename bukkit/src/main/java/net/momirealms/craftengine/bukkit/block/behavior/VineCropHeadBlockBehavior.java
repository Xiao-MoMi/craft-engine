package net.momirealms.craftengine.bukkit.block.behavior;

import net.momirealms.craftengine.bukkit.block.BukkitBlockManager;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.DirectionUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.UpdateFlags;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviorFactory;
import net.momirealms.craftengine.core.block.behavior.BonemealableBlock;
import net.momirealms.craftengine.core.block.behavior.RandomTickBlock;
import net.momirealms.craftengine.core.block.property.BooleanProperty;
import net.momirealms.craftengine.core.block.property.IntegerProperty;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.plugin.config.ConfigConstants;
import net.momirealms.craftengine.core.plugin.config.ConfigKeys;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.plugin.context.number.NumberProvider;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.random.RandomUtils;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.event.CraftEventFactoryProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelHeightAccessorProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelWriterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BlocksProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.SupportTypeProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

public final class VineCropHeadBlockBehavior extends AbstractCanSurviveBlockBehavior implements BonemealableBlock, RandomTickBlock {
    public static final BlockBehaviorFactory<VineCropHeadBlockBehavior> FACTORY = new Factory();
    public final int maxHeight;
    public final IntegerProperty ageProperty;
    @Nullable
    public final Property<Boolean> berriesProperty;
    public final float growSpeed;
    public final int baseGrowth;
    public final float extraGrowChance;
    public final boolean direction;
    public final Key body;
    public final boolean isBoneMealGrow;
    @Nullable
    public final NumberProvider boneMealGrowBlocks;

    private VineCropHeadBlockBehavior(BlockDefinition blockDefinition,
                                      IntegerProperty ageProperty,
                                      @Nullable Property<Boolean> berriesProperty,
                                      int maxHeight,
                                      float growSpeed,
                                      boolean direction,
                                      Key body,
                                      int dealy,
                                      boolean isBoneMealGrow,
                                      @Nullable NumberProvider boneMealGrowBlocks
    ) {
        super(blockDefinition, dealy);
        this.ageProperty = ageProperty;
        this.berriesProperty = berriesProperty;
        this.maxHeight = maxHeight;
        this.growSpeed = growSpeed;
        this.baseGrowth = (int) growSpeed;
        this.extraGrowChance = growSpeed - baseGrowth;
        this.direction = direction;
        this.body = body;
        this.isBoneMealGrow = isBoneMealGrow;
        this.boneMealGrowBlocks = boneMealGrowBlocks;
    }

    @Override
    public boolean canRandomlyTick(ImmutableBlockState state) {
        return true;
    }

    @Override
    public void randomTick(Object thisBlock, Object[] args) {
        Object blockState = args[0];
        Object level = args[1];
        Object blockPos = args[2];
        ImmutableBlockState currentState = BlockStateUtils.getNullableCustomBlockState(blockState);
        if (currentState == null) {
            return;
        }
        Object targetPos = this.direction ? LocationUtils.above(blockPos) : LocationUtils.below(blockPos);
        if (!this.canExtend(level, blockPos, targetPos)) {
            return;
        }
        int age = currentState.get(this.ageProperty) + this.baseGrowth;
        if (age < this.ageProperty.max && this.extraGrowChance > 0 && RandomUtils.generateRandomFloat(0, 1) < this.extraGrowChance) {
            age++;
        }
        if (age < this.ageProperty.max) {
            LevelWriterProxy.INSTANCE.setBlock(level, blockPos, currentState.with(this.ageProperty, age).customBlockState().minecraftState(), UpdateFlags.UPDATE_NONE);
            return;
        }
        Object newHead = super.blockDefinition.defaultState().customBlockState().minecraftState();
        if (!CraftEventFactoryProxy.INSTANCE.handleBlockSpreadEvent(level, blockPos, targetPos, newHead, UpdateFlags.UPDATE_ALL)) {
            return;
        }
        // Neighbor updates may have converted the original head during placement.
        if (BlockGetterProxy.INSTANCE.getBlockState(level, blockPos) != blockState) {
            return;
        }
        Object placedState = BlockGetterProxy.INSTANCE.getBlockState(level, targetPos);
        if (!BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.is$0(placedState, thisBlock)) {
            return;
        }
        boolean hasBerries = this.berriesProperty != null && currentState.get(this.berriesProperty);
        Object convertedState = this.convertBody(hasBerries);
        if (convertedState != null) {
            LevelWriterProxy.INSTANCE.setBlock(level, blockPos, convertedState, UpdateFlags.UPDATE_NONE);
        }
    }

    private boolean canExtend(Object level, Object blockPos, Object targetPos) {
        if (LevelHeightAccessorProxy.INSTANCE.isOutsideBuildHeight(level, targetPos) || BlockGetterProxy.INSTANCE.getBlockState(level, targetPos) != BlocksProxy.AIR$defaultState) {
            return false;
        }
        return this.maxHeight == -1 || this.getCurrentHeight(level, blockPos) < this.maxHeight;
    }

    @Override
    public Object updateShape(Object thisBlock, Object[] args) {
        Object state = args[0];
        Direction direction = DirectionUtils.fromNMSDirection(args[updateShape$direction]);
        Optional<ImmutableBlockState> optionalCustomState = BlockStateUtils.getOptionalCustomBlockState(state);
        if (optionalCustomState.isEmpty() || direction != (this.direction ? Direction.UP : Direction.DOWN)) {
            return super.updateShape(thisBlock, args);
        }

        ImmutableBlockState thisBlockState = optionalCustomState.get();
        Key thisBlockId = thisBlockState.owner().value().id();
        Object neighborState = args[updateShape$neighborState];
        Optional<ImmutableBlockState> optionalCustomNeighborState = BlockStateUtils.getOptionalCustomBlockState(neighborState);
        Key neighborBlockId = optionalCustomNeighborState.isPresent()
                ? optionalCustomNeighborState.get().owner().value().id()
                : BlockStateUtils.getBlockOwnerIdFromState(neighborState);
        if (thisBlockId.equals(neighborBlockId)) {
            boolean berries = berriesProperty != null ? thisBlockState.get(berriesProperty) : false;
            Object bodyBlock = this.convertBody(berries);
            if (bodyBlock != null) return bodyBlock;
        }

        return super.updateShape(thisBlock, args);
    }

    @Override
    protected boolean canSurvive(Object thisBlock, Object state, Object level, Object blockPos) {
        Object attachedToPos = this.direction ? LocationUtils.below(blockPos) : LocationUtils.above(blockPos);
        Object attachedToState = BlockGetterProxy.INSTANCE.getBlockState(level, attachedToPos);

        boolean faceSturdy = BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.isFaceSturdy(
                attachedToState, level, attachedToPos, DirectionUtils.toNMSDirection(this.direction ? Direction.UP : Direction.DOWN), SupportTypeProxy.FULL
        );
        if (faceSturdy) return true;

        Optional<ImmutableBlockState> optionalTargetBlockState = BlockStateUtils.getOptionalCustomBlockState(attachedToState);
        Key targetBlockId = optionalTargetBlockState.isPresent()
                ? optionalTargetBlockState.get().owner().value().id()
                : BlockStateUtils.getBlockOwnerIdFromState(attachedToState);
        if (this.body.equals(targetBlockId)) return true;

        Optional<ImmutableBlockState> optionalBlockState = BlockStateUtils.getOptionalCustomBlockState(state);
        if (optionalBlockState.isEmpty()) return false;
        Key thisId = optionalBlockState.get().owner().value().id();
        return thisId.equals(targetBlockId);
    }

    @Override
    public boolean isValidBonemealTarget(Object thisBlock, Object[] args) {
        Object level = args[0];
        Object blockPos = args[1];
        Object state = args[2];

        if (!this.isBoneMealGrow) {
            ImmutableBlockState customState = BlockStateUtils.getNullableCustomBlockState(state);
            return this.berriesProperty != null && customState != null && !customState.get(this.berriesProperty);
        }
        if (BukkitBlockManager.instance().blockById(this.body).isEmpty()) {
            return false;
        }
        Object targetPos = this.direction ? LocationUtils.above(blockPos) : LocationUtils.below(blockPos);
        return this.canExtend(level, blockPos, targetPos);
    }

    @Override
    public boolean isBonemealSuccess(Object thisBlock, Object[] args) {
        return true;
    }

    @Override
    public void performBonemeal(Object thisBlock, Object[] args) {
        Object level = args[0];
        Object blockPos = args[2];
        ImmutableBlockState customState = BlockStateUtils.getNullableCustomBlockState(args[3]);
        if (customState == null) {
            return;
        }
        if (!this.isBoneMealGrow) {
            LevelWriterProxy.INSTANCE.setBlock(level, blockPos, customState.with(this.berriesProperty, true).customBlockState().minecraftState(), UpdateFlags.UPDATE_ALL);
            return;
        }
        int growth = this.getBlocksToGrowWhenBoneMealed();
        if (this.maxHeight != -1) {
            growth = Math.min(growth, this.maxHeight - this.getCurrentHeight(level, blockPos));
        }
        int headAge = Math.min(customState.get(this.ageProperty) + 1, this.ageProperty.max);
        Object nextState = customState.with(this.ageProperty, headAge).customBlockState().minecraftState();
        for (int i = 1; i <= growth; i++) {
            Object nextPos = this.direction ? LocationUtils.above(blockPos, i) : LocationUtils.below(blockPos, i);
            if (LevelHeightAccessorProxy.INSTANCE.isOutsideBuildHeight(level, nextPos) || BlockGetterProxy.INSTANCE.getBlockState(level, nextPos) != BlocksProxy.AIR$defaultState) {
                break;
            }
            LevelWriterProxy.INSTANCE.setBlock(level, nextPos, nextState, UpdateFlags.UPDATE_ALL);
        }
    }

    // 计算作物当前高度
    private int getCurrentHeight(Object level, Object blockPos) {
        int currentHeight = 1;
        BlockPos currentPos = LocationUtils.fromBlockPos(blockPos);
        for (;;) {
            Object nextPos = LocationUtils.toBlockPos(currentPos.x(), this.direction ? currentPos.y() - currentHeight : currentPos.y() + currentHeight, currentPos.z());
            Object nextState = BlockGetterProxy.INSTANCE.getBlockState(level, nextPos);
            Optional<ImmutableBlockState> optionalBelowCustomState = BlockStateUtils.getOptionalCustomBlockState(nextState);
            if (optionalBelowCustomState.isPresent() && optionalBelowCustomState.get().owner().value().id().equals(this.body)) {
                currentHeight++;
            } else {
                break;
            }
        }
        return currentHeight;
    }

    // 计算骨粉催熟后生长高度
    private int getBlocksToGrowWhenBoneMealed() {
        if (this.boneMealGrowBlocks != null) {
            this.boneMealGrowBlocks.getInt();
        }
        return 1;
    }

    // 转换成 Body 方块
    private Object convertBody(boolean berries) {
        Optional<BlockDefinition> optionalBodyBlock = BukkitBlockManager.instance().blockById(this.body);
        if (optionalBodyBlock.isPresent()) {
            BlockDefinition headBlock = optionalBodyBlock.get();
            BooleanProperty berriesProperty = (BooleanProperty) headBlock.getProperty("berries");
            return Optional.of(headBlock.defaultState())
                    .map(it -> berriesProperty != null ? it.with(berriesProperty, berries) : it)
                    .map(it -> it.customBlockState().minecraftState())
                    .orElse(null);
        }
        return null;
    }

    private static class Factory implements BlockBehaviorFactory<VineCropHeadBlockBehavior> {
        private static final String[] MAX_HEIGHT = ConfigKeys.of("max_height");
        private static final String[] GROW_SPEED = ConfigKeys.of("grow_speed");
        private static final String[] BONE_MEAL = ConfigKeys.of("bone_meal");
        private static final String[] GROW_BLOCKS = ConfigKeys.of("grow_blocks");

        @Override
        public VineCropHeadBlockBehavior create(BlockDefinition block, ConfigSection section) {
            boolean boneMealBehavior = false; // false 代表 berries, true 代表 grow
            NumberProvider growBlocks = null;
            ConfigSection boneMealSection = section.getSection(BONE_MEAL);
            if (boneMealSection != null) {
                boneMealBehavior = boneMealSection.getString("behavior", "berries").equalsIgnoreCase("grow");
                if (boneMealBehavior) {
                    growBlocks = boneMealSection.getNumber(GROW_BLOCKS, ConfigConstants.CONSTANT_ONE);
                }
            }

            return new VineCropHeadBlockBehavior(
                    block,
                    (IntegerProperty) BlockBehaviorFactory.getProperty(section.path(), block, "age", Integer.class),
                    BlockBehaviorFactory.getOptionalProperty(block, "berries", Boolean.class),
                    section.getInt(MAX_HEIGHT, -1),
                    section.getFloat(GROW_SPEED, 1f),
                    section.getString("direction", "up").equalsIgnoreCase("up"),
                    section.getNonNullIdentifier("body"),
                    section.getInt("delay", 1),
                    boneMealBehavior,
                    growBlocks
            );
        }
    }
}
