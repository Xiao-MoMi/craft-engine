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
import net.momirealms.craftengine.core.block.behavior.RandomTickBlock;
import net.momirealms.craftengine.core.block.property.BooleanProperty;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.plugin.config.ConfigKeys;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.plugin.config.ConfigValue;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.random.RandomUtils;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.event.CraftEventFactoryProxy;
import net.momirealms.craftengine.proxy.minecraft.core.BlockPosProxy;
import net.momirealms.craftengine.proxy.minecraft.core.DirectionProxy;
import net.momirealms.craftengine.proxy.minecraft.core.registries.BuiltInRegistriesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BlockProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BlocksProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.StateHolderProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.properties.BlockStatePropertiesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.material.FluidStateProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.material.FluidsProxy;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public final class BuddingBlockBehavior extends BukkitBlockBehavior implements RandomTickBlock {
    public static final BlockBehaviorFactory<BuddingBlockBehavior> FACTORY = new Factory();
    public final float growthChance;
    public final List<Key> blocks;

    private BuddingBlockBehavior(BlockDefinition blockDefinition, float growthChance, List<Key> blocks) {
        super(blockDefinition);
        this.growthChance = growthChance;
        this.blocks = List.copyOf(blocks);
    }

    @Override
    public void randomTick(Object thisBlock, Object[] args) {
        if (RandomUtils.generateRandomFloat(0, 1) >= this.growthChance) {
            return;
        }
        Object level = args[1];
        Object source = args[2];
        Object nmsDirection = DirectionProxy.VALUES[RandomUtils.generateRandomInt(0, 6)];
        Object target = BlockPosProxy.INSTANCE.relative(source, nmsDirection);
        Object blockState = BlockGetterProxy.INSTANCE.getBlockState(level, target);
        boolean spread = canClusterGrowAtState(blockState);
        Key nextBlock;
        if (spread) {
            nextBlock = this.blocks.getFirst();
        } else {
            ImmutableBlockState customState = BlockStateUtils.getNullableCustomBlockState(blockState);
            Key blockId = customState != null ? customState.owner().value().id() : BlockStateUtils.getBlockOwnerIdFromState(blockState);
            int index = this.blocks.indexOf(blockId);
            if (index < 0 || index == this.blocks.size() - 1) {
                return;
            }
            nextBlock = this.blocks.get(index + 1);
        }
        Object nextState = this.createBudState(nextBlock, nmsDirection, blockState);
        if (nextState == null) {
            return;
        }
        if (spread) {
            CraftEventFactoryProxy.INSTANCE.handleBlockSpreadEvent(level, source, target, nextState, UpdateFlags.UPDATE_ALL);
        } else {
            BlockStateUtils.growBlock(level, target, nextState, UpdateFlags.UPDATE_ALL);
        }
    }

    @Override
    public boolean canRandomlyTick(ImmutableBlockState state) {
        return true;
    }

    @Nullable
    @SuppressWarnings("unchecked")
    private Object createBudState(Key blockId, Object nmsDirection, Object blockState) {
        boolean inWater = FluidStateProxy.INSTANCE.getType(BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.getFluidState(blockState)) == FluidsProxy.WATER;
        BlockDefinition blockDefinition = BukkitBlockManager.instance().blockById(blockId).orElse(null);
        if (blockDefinition != null) {
            ImmutableBlockState newState = blockDefinition.defaultState();
            Property<Direction> facing = (Property<Direction>) blockDefinition.getProperty("facing");
            if (facing != null) {
                newState = newState.with(facing, DirectionUtils.fromNMSDirection(nmsDirection));
            }
            BooleanProperty waterlogged = (BooleanProperty) blockDefinition.getProperty("waterlogged");
            if (waterlogged != null) {
                newState = newState.with(waterlogged, inWater);
            }
            return newState.customBlockState().minecraftState();
        }
        Object block = RegistryUtils.getRegistryValue(BuiltInRegistriesProxy.BLOCK, KeyUtils.toIdentifier(blockId));
        if (block == null) {
            return null;
        }
        Object newState = BlockProxy.INSTANCE.getDefaultBlockState(block);
        newState = StateHolderProxy.INSTANCE.trySetValue(newState, BlockStatePropertiesProxy.WATERLOGGED, inWater);
        return StateHolderProxy.INSTANCE.trySetValue(newState, BlockStatePropertiesProxy.FACING, (Comparable<?>) nmsDirection);
    }

    public static boolean canClusterGrowAtState(Object state) {
        return BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.isAir(state)
                || BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.is$0(state, BlocksProxy.WATER)
                && FluidStateProxy.INSTANCE.getAmount(BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.getFluidState(state)) == 8;
    }

    private static class Factory implements BlockBehaviorFactory<BuddingBlockBehavior> {
        private static final String[] GROWTH_CHANCE = ConfigKeys.of("growth_chance");

        @Override
        public BuddingBlockBehavior create(BlockDefinition block, ConfigSection section) {
            return new BuddingBlockBehavior(block, section.getFloat(GROWTH_CHANCE, 0.2f), section.getList("blocks", ConfigValue::getAsIdentifier));
        }
    }
}
