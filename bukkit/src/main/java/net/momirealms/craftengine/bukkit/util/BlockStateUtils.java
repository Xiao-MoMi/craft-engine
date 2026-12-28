package net.momirealms.craftengine.bukkit.util;

import net.momirealms.craftengine.bukkit.block.BukkitBlockManager;
import net.momirealms.craftengine.core.block.BlockRegistryMirror;
import net.momirealms.craftengine.core.block.BlockStateWrapper;
import net.momirealms.craftengine.core.block.DelegatingBlockState;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.setting.BlockSettings;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.ItemUtils;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.CraftWorldProxy;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.block.CraftBlockStateProxy;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.block.data.CraftBlockDataProxy;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.event.CraftEventFactoryProxy;
import net.momirealms.craftengine.proxy.minecraft.core.IdMapProxy;
import net.momirealms.craftengine.proxy.minecraft.core.RegistryProxy;
import net.momirealms.craftengine.proxy.minecraft.core.registries.BuiltInRegistriesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.item.ItemStackProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelWriterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BlockProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BonemealSourceProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BonemealableBlockProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.StateDefinitionProxy;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.event.block.BlockFadeEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;

public final class BlockStateUtils {
    private BlockStateUtils() {}

    public static boolean growBlock(Object level, Object pos, Object state, int flags) {
        if (VersionHelper.isOrAbove1_21_5) {
            return CraftEventFactoryProxy.INSTANCE.handleBlockGrowEvent(level, pos, state, flags);
        }
        return CraftEventFactoryProxy.INSTANCE.handleBlockGrowEvent(level, pos, state);
    }

    public static boolean fadeBlock(Object level, Object pos, Object state, int flags) {
        BlockFadeEvent event = CraftEventFactoryProxy.INSTANCE.callBlockFadeEvent(level, pos, state);
        if (event.isCancelled()) {
            return false;
        }
        return LevelWriterProxy.INSTANCE.setBlock(level, pos, CraftBlockStateProxy.INSTANCE.getHandle(event.getNewState()), flags);
    }

    public static boolean isValidBonemealTarget(Object block, Object level, Object pos, Object state) {
        if (VersionHelper.isOrAbove26_3) {
            return BonemealableBlockProxy.INSTANCE.isValidBonemealTarget(block, level, pos, state, BonemealSourceProxy.INTERACTION);
        }
        if (VersionHelper.isOrAbove1_20_2) {
            return BonemealableBlockProxy.INSTANCE.isValidBonemealTarget(block, level, pos, state);
        }
        return BonemealableBlockProxy.INSTANCE.isValidBonemealTarget(block, level, pos, state, true);
    }

    public static boolean isTag(BlockData blockData, Key tag) {
        return isTag(blockDataToBlockState(blockData), tag);
    }

    public static boolean isTag(Object blockState, Key tag) {
        return BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.is$1(blockState, BlockTags.getOrCreate(tag));
    }

    public static BlockStateWrapper toBlockStateWrapper(BlockData blockData) {
        Object state = blockDataToBlockState(blockData);
        return toBlockStateWrapper(state);
    }

    public static BlockStateWrapper toBlockStateWrapper(Object blockState) {
        int id = blockStateToId(blockState);
        return BlockRegistryMirror.byId(id);
    }

    public static boolean isCorrectTool(@NotNull ImmutableBlockState state, @Nullable Item itemInHand) {
        BlockSettings settings = state.settings();
        int power = settings.requiredBreakPower();
        boolean requiresCorrectTool = settings.requireCorrectTool();
        if (!requiresCorrectTool && power <= 0) return true;
        if (itemInHand == null || itemInHand.isEmpty()) return false;
        if (requiresCorrectTool) {
            if (!settings.isCorrectTool(itemInHand.id()) && !(settings.respectToolComponent() && ItemStackProxy.INSTANCE.isCorrectToolForDrops(itemInHand.minecraftItem(), state.customBlockState().minecraftState()))) {
                return false;
            }
        }
        if (power > 0) {
            return ItemUtils.breakPower(itemInHand) >= settings.requiredBreakPower();
        }
        return true;
    }

    public static List<Object> getPossibleBlockStates(Key block) {
        Object blockIns = RegistryUtils.getRegistryValue(BuiltInRegistriesProxy.BLOCK, KeyUtils.toIdentifier(block));
        Object definition = BlockProxy.INSTANCE.getStateDefinition(blockIns);
        return StateDefinitionProxy.INSTANCE.getStates(definition);
    }

    public static BlockData fromBlockData(Object blockState) {
        if (VersionHelper.hasPaperPatch) {
            return BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.asBlockData(blockState);
        } else {
            return CraftBlockDataProxy.INSTANCE.fromData(blockState);
        }
    }

    public static int blockDataToId(BlockData blockData) {
        return blockStateToId(blockDataToBlockState(blockData));
    }

    public static Key getBlockOwnerIdFromData(BlockData block) {
        return getBlockOwnerIdFromState(blockDataToBlockState(block));
    }

    public static Key getBlockOwnerIdFromState(Object blockState) {
        Object blockOwner = BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.getBlock(blockState);
        Object identifier = RegistryProxy.INSTANCE.getKey(BuiltInRegistriesProxy.BLOCK, blockOwner);
        return KeyUtils.identifierToKey(identifier);
    }

    public static Object blockDataToBlockState(BlockData blockData) {
        return CraftBlockDataProxy.INSTANCE.getState(blockData);
    }

    public static Object idToBlockState(int id) {
        return IdMapProxy.INSTANCE.byId(BlockProxy.BLOCK_STATE_REGISTRY, id);
    }

    public static int blockStateToId(Object blockState) {
        return IdMapProxy.INSTANCE.getId(BlockProxy.BLOCK_STATE_REGISTRY, blockState);
    }

    public static Object getBlockOwner(Object blockState) {
        return BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.getBlock(blockState);
    }

    public static boolean isOcclude(Object state) {
        return BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.isCanOcclude(state);
    }

    public static boolean isReplaceable(Object state) {
        return BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.isReplaceable(state);
    }

    public static boolean isVanillaBlock(Object state) {
        return !(state instanceof DelegatingBlockState);
    }

    public static boolean isCustomBlock(Object state) {
        return state instanceof DelegatingBlockState;
    }

    public static boolean isVanillaBlock(int id) {
        return BukkitBlockManager.instance().isVanillaBlockState(id);
    }

    public static int vanillaBlockStateCount() {
        return BukkitBlockManager.instance().vanillaBlockStateCount();
    }

    public static Optional<ImmutableBlockState> getOptionalCustomBlockState(Object state) {
        if (state instanceof DelegatingBlockState holder) {
            return Optional.ofNullable(holder.blockState());
        } else {
            return Optional.empty();
        }
    }

    @Nullable
    public static ImmutableBlockState getNullableCustomBlockState(Object state) {
        if (state instanceof DelegatingBlockState holder) {
            return holder.blockState();
        } else {
            return null;
        }
    }

    public static Object getBlockState(Block block) {
        return BlockGetterProxy.INSTANCE.getBlockState(CraftWorldProxy.INSTANCE.getWorld(block.getWorld()), LocationUtils.toBlockPos(block.getX(), block.getY(), block.getZ()));
    }

    public static Key getBlockOwner(Block block) {
        Object blockState = getBlockState(block);
        Optional<ImmutableBlockState> optionalCustomBlockState = getOptionalCustomBlockState(blockState);
        if (optionalCustomBlockState.isPresent()) {
            return optionalCustomBlockState.get().owner().value().id();
        }
        return getBlockOwnerIdFromState(blockState);
    }

    public static boolean isBurnable(Object blockState) {
        return BukkitBlockManager.instance().isBurnable(blockState);
    }

    public static String getDescriptionId(Object blockState) {
        if (VersionHelper.isOrAbove1_21_2) {
            return BlockBehaviourProxy.INSTANCE.getDescriptionId(getBlockOwner(blockState));
        } else {
            return BlockProxy.INSTANCE.getDescriptionId(getBlockOwner(blockState));
        }
    }
}
