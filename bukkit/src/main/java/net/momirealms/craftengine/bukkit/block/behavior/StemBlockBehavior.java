package net.momirealms.craftengine.bukkit.block.behavior;

import net.momirealms.craftengine.bukkit.block.BukkitBlockManager;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.DirectionUtils;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.bukkit.util.RegistryUtils;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.UpdateFlags;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviorFactory;
import net.momirealms.craftengine.core.block.behavior.BonemealableBlock;
import net.momirealms.craftengine.core.block.behavior.PathFindingBlock;
import net.momirealms.craftengine.core.block.behavior.RandomTickBlock;
import net.momirealms.craftengine.core.block.property.IntegerProperty;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.plugin.config.ConfigKeys;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.LazyReference;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.core.util.random.RandomUtils;
import net.momirealms.craftengine.proxy.minecraft.core.BlockPosProxy;
import net.momirealms.craftengine.proxy.minecraft.core.DirectionProxy;
import net.momirealms.craftengine.proxy.minecraft.core.registries.BuiltInRegistriesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelWriterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BlockProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.pathfinder.PathComputationTypeProxy;

import java.util.List;
import java.util.Set;

public final class StemBlockBehavior extends BukkitBlockBehavior implements PathFindingBlock, BonemealableBlock, RandomTickBlock {
    public static final BlockBehaviorFactory<StemBlockBehavior> FACTORY = new Factory();
    public final IntegerProperty ageProperty;
    public final Key fruit;
    public final Key attachedStem;
    public final int minGrowLight;
    public final int maxGrowLight;
    public final List<Object> tagsCanSurviveOn;
    public final LazyReference<Set<Object>> blockStatesCanSurviveOn;

    private StemBlockBehavior(
            BlockDefinition blockDefinition,
            IntegerProperty ageProperty,
            Key fruit,
            Key attachedStem,
            int minGrowLight,
            int maxGrowLight,
            List<Object> tags,
            LazyReference<Set<Object>> blockStates
    ) {
        super(blockDefinition);
        this.ageProperty = ageProperty;
        this.fruit = fruit;
        this.attachedStem = attachedStem;
        this.minGrowLight = minGrowLight;
        this.maxGrowLight = maxGrowLight;
        this.tagsCanSurviveOn = tags;
        this.blockStatesCanSurviveOn = blockStates;
    }

    @Override
    public boolean canRandomlyTick(ImmutableBlockState state) {
        return true;
    }

    @Override
    public boolean isPathFindable(Object thisBlock, Object[] args) {
        return (VersionHelper.isOrAbove1_20_5 ? args[1] : args[3]).equals(PathComputationTypeProxy.AIR)
                && !BlockBehaviourProxy.INSTANCE.hasCollision(thisBlock) || super.isPathFindable(thisBlock, args);
    }

    @Override
    public void randomTick(Object thisBlock, Object[] args) {
        Object state = args[0];
        Object level = args[1];
        Object pos = args[2];
        int brightness = CropBlockBehavior.getRawBrightness(level, pos);
        if (brightness < this.minGrowLight || brightness > this.maxGrowLight) {
            return;
        }
        ImmutableBlockState customState = BlockStateUtils.getNullableCustomBlockState(state);
        if (customState == null || customState.isEmpty()) {
            return;
        }
        int age = customState.get(this.ageProperty);
        if (age < this.ageProperty.max) {
            Object nextState = customState.with(this.ageProperty, age + 1).customBlockState().minecraftState();
            BlockStateUtils.growBlock(level, pos, nextState, UpdateFlags.UPDATE_CLIENTS);
            return;
        }
        Object randomDirection = DirectionProxy.VALUES[RandomUtils.generateRandomInt(2, 6)];
        Object blockPos = BlockPosProxy.INSTANCE.relative(pos, randomDirection);
        if (!BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.isAir(BlockGetterProxy.INSTANCE.getBlockState(level, blockPos))) {
            return;
        }
        Object blockState = BlockGetterProxy.INSTANCE.getBlockState(level, BlockPosProxy.INSTANCE.relative(blockPos, DirectionProxy.DOWN));
        if (!mayPlaceFruit(blockState)) {
            return;
        }
        BlockDefinition fruit = BukkitBlockManager.instance().blockById(this.fruit).orElse(null);
        Object fruitState;
        if (fruit != null) {
            fruitState = fruit.defaultState().customBlockState().minecraftState();
        } else if (this.fruit.isMinecraftNamespace()) {
            Object block = RegistryUtils.getRegistryValue(BuiltInRegistriesProxy.BLOCK, KeyUtils.toIdentifier(this.fruit));
            fruitState = BlockProxy.INSTANCE.getDefaultBlockState(block);
        } else {
            return;
        }
        BlockDefinition attachedStem = BukkitBlockManager.instance().blockById(this.attachedStem).orElse(null);
        if (attachedStem == null) {
            return;
        }
        @SuppressWarnings("unchecked")
        Property<Direction> facing = (Property<Direction>) attachedStem.getProperty("facing");
        if (facing == null || !BlockStateUtils.growBlock(level, blockPos, fruitState, UpdateFlags.UPDATE_ALL)) {
            return;
        }
        Object placed = BlockGetterProxy.INSTANCE.getBlockState(level, blockPos);
        if (!BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.is$0(placed, BlockStateUtils.getBlockOwner(fruitState)) || BlockGetterProxy.INSTANCE.getBlockState(level, pos) != state) {
            return;
        }
        Object attachedState = attachedStem.defaultState().with(facing, DirectionUtils.fromNMSDirection(randomDirection)).customBlockState().minecraftState();
        LevelWriterProxy.INSTANCE.setBlock(level, pos, attachedState, UpdateFlags.UPDATE_ALL);
    }

    @Override
    public boolean isValidBonemealTarget(Object thisBlock, Object[] args) {
        ImmutableBlockState state = BlockStateUtils.getNullableCustomBlockState(args[2]);
        return state != null && !state.isEmpty() && state.get(this.ageProperty) < this.ageProperty.max;
    }

    @Override
    public boolean isBonemealSuccess(Object thisBlock, Object[] args) {
        return true;
    }

    @Override
    public void performBonemeal(Object thisBlock, Object[] args) {
        ImmutableBlockState state = BlockStateUtils.getNullableCustomBlockState(args[3]);
        if (state == null || state.isEmpty()) {
            return;
        }
        int age = state.get(this.ageProperty);
        if (age >= this.ageProperty.max) {
            return;
        }
        Object level = args[0];
        Object pos = args[2];
        int nextAge = Math.min(this.ageProperty.max, age + RandomUtils.generateRandomInt(2, 6));
        Object nextState = state.with(this.ageProperty, nextAge).customBlockState().minecraftState();
        if (!BlockStateUtils.growBlock(level, pos, nextState, UpdateFlags.UPDATE_CLIENTS)) {
            return;
        }
        if (nextAge == this.ageProperty.max && BlockGetterProxy.INSTANCE.getBlockState(level, pos) == nextState) {
            BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.randomTick(nextState, level, pos, LevelProxy.INSTANCE.getRandom(level));
        }
    }

    private boolean mayPlaceFruit(Object belowState) {
        for (Object tag : this.tagsCanSurviveOn) {
            if (BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.is$1(belowState, tag)) {
                return true;
            }
        }
        return this.blockStatesCanSurviveOn.get().contains(belowState);
    }

    private static class Factory implements BlockBehaviorFactory<StemBlockBehavior> {
        private static final String[] ATTACHED_STEM = ConfigKeys.of("attached_stem");
        private static final String[] LIGHT_REQUIREMENT = ConfigKeys.of("light_requirement");
        private static final String[] MAX_LIGHT_REQUIREMENT = ConfigKeys.of("max_light_requirement");

        @Override
        public StemBlockBehavior create(BlockDefinition block, ConfigSection section) {
            AbstractCanSurviveBlockBehavior.TagsAndState data = AbstractCanSurviveBlockBehavior.readTagsAndState(section, "fruit_bottom");
            return new StemBlockBehavior(
                    block,
                    (IntegerProperty) BlockBehaviorFactory.getProperty(section.path(), block, "age", Integer.class),
                    section.getNonNullIdentifier("fruit"),
                    section.getNonNullIdentifier(ATTACHED_STEM),
                    section.getInt(LIGHT_REQUIREMENT, 0),
                    section.getInt(MAX_LIGHT_REQUIREMENT, 15),
                    data.tags(),
                    data.blockStates()
            );
        }
    }
}
