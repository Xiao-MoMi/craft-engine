package net.momirealms.craftengine.bukkit.compatibility.worldedit;

import net.momirealms.craftengine.bukkit.util.LightUtils;
import net.momirealms.craftengine.core.block.DelegatingBlockState;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.InactiveBlockDefinition;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.world.chunk.CESection;
import net.momirealms.craftengine.core.world.chunk.Palette;
import net.momirealms.craftengine.core.world.chunk.PalettedContainer;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.BitSet;

final class FaweSectionPalette {
    static final int SIZE = PalettedContainer.PaletteProvider.CUSTOM_BLOCK_STATE.getContainerSize();

    private FaweSectionPalette() {
    }

    static boolean isPlain(@Nullable ImmutableBlockState state) {
        return state != null
            && !state.isEmpty()
            && !(state.owner().value() instanceof InactiveBlockDefinition)
            && !state.hasBlockEntity()
            && !state.hasConstantBlockEntityRenderer()
            && state.customBlockState() != null
            && state.visualBlockState() != null
            && state.settings() != null
            && state.settings().destroyStageDisplay() == null;
    }

    static CESection uniform(int layer, ImmutableBlockState state) {
        return new CESection(layer, new PalettedContainer<>(null, state, PalettedContainer.PaletteProvider.CUSTOM_BLOCK_STATE));
    }

    @Nullable
    static CESection prepare(int layer, char[] blocks, ImmutableBlockState[] states) {
        ImmutableBlockState first = states[blocks[0]];
        if (first == null) {
            return null;
        }
        // 新调色板以首个状态填满整个区段，只有不同的位置需要写入。
        PalettedContainer<ImmutableBlockState> palette = new PalettedContainer<>(null, first, PalettedContainer.PaletteProvider.CUSTOM_BLOCK_STATE);
        for (int i = 1; i < SIZE; i++) {
            ImmutableBlockState state = states[blocks[i]];
            if (state == null) {
                return null;
            }
            if (state != first) {
                palette.set(i, state);
            }
        }
        return new CESection(layer, palette);
    }

    enum Result {
        FALLBACK, UNCHANGED, REPLACE
    }

    static Result checkReplacement(CESection previous, CESection prepared) {
        PalettedContainer.Data<ImmutableBlockState> before = previous.statesContainer.dataAcquire();
        PalettedContainer.Data<ImmutableBlockState> after = prepared.statesContainer.dataAcquire();
        // 新调色板的每个条目都在使用，任一状态需要单独处理就回退。
        boolean checkLight = Config.enableBlockLightSystem();
        Object reference = null;
        int size = after.palette().getSize();
        for (int i = 0; i < size; i++) {
            ImmutableBlockState state = after.palette().get(i);
            if (state.isEmpty()) {
                continue;
            }
            if (!canReplaceState(state, checkLight, reference)) {
                return Result.FALLBACK;
            }
            if (checkLight && reference == null) {
                reference = state.customBlockState().minecraftState();
            }
        }
        if (!previous.isEmpty() && !canReplacePrevious(before, checkLight, reference)) {
            return Result.FALLBACK;
        }

        // 整段覆盖直接采用 FAWE 的写入结果，仅比较 CE 调色板和压缩索引以跳过重复保存。
        if (before.palette().getSize() != size || before.storage().getElementBits() != after.storage().getElementBits()) {
            return Result.REPLACE;
        }
        for (int i = 0; i < size; i++) {
            if (before.palette().get(i) != after.palette().get(i)) {
                return Result.REPLACE;
            }
        }
        return Arrays.equals(before.storage().getData(), after.storage().getData()) ? Result.UNCHANGED : Result.REPLACE;
    }

    private static boolean canReplacePrevious(PalettedContainer.Data<ImmutableBlockState> data, boolean checkLight, @Nullable Object reference) {
        Palette<ImmutableBlockState> palette = data.palette();
        BitSet used = null;
        for (int i = 0; i < palette.getSize(); i++) {
            ImmutableBlockState state = palette.get(i);
            if (state.isEmpty() || canReplaceState(state, checkLight, reference)) {
                continue;
            }
            if (palette.getSize() == 1) {
                return false;
            }
            // 调色板可能留有已移除的容器或光源，仅实际使用的状态需要回退。
            if (used == null) {
                used = new BitSet(palette.getSize());
                data.storage().forEach(used::set);
            }
            if (used.get(i)) {
                return false;
            }
        }
        return true;
    }

    private static boolean canReplaceState(ImmutableBlockState state, boolean checkLight, @Nullable Object reference) {
        if (!isPlain(state)) {
            return false;
        }
        Object nativeState = state.customBlockState().minecraftState();
        if (!(nativeState instanceof DelegatingBlockState custom) || custom.blockState() != state) {
            return false;
        }
        if (checkLight && LightUtils.hasDifferentLightProperties(nativeState, state.visualBlockState().minecraftState())) {
            return false;
        }
        return reference == null || !LightUtils.hasDifferentLightProperties(nativeState, reference);
    }
}
