package net.momirealms.craftengine.core.world.chunk.serialization;

import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.EmptyBlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.InactiveBlockDefinition;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.logger.Debugger;
import net.momirealms.craftengine.core.registry.BlockRegistry;
import net.momirealms.craftengine.core.registry.BuiltInRegistries;
import net.momirealms.craftengine.core.registry.Holder;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.chunk.CESection;
import net.momirealms.craftengine.core.world.chunk.PalettedContainer;
import net.momirealms.sparrow.nbt.CompoundTag;
import net.momirealms.sparrow.nbt.ListTag;
import net.momirealms.sparrow.nbt.LongArrayTag;
import net.momirealms.sparrow.nbt.Tag;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public final class DefaultSectionSerializer {
    private DefaultSectionSerializer() {}

    @NotNull
    public static CompoundTag serialize(@NotNull CESection section) {
        PalettedContainer.PackedData<ImmutableBlockState> packed = section.statesContainer.pack(null, PalettedContainer.PaletteProvider.CUSTOM_BLOCK_STATE);
        ListTag palettes = new ListTag();
        List<ImmutableBlockState> states = packed.paletteEntries();
        CompoundTag sectionNbt = new CompoundTag();
        sectionNbt.putByte("y", (byte) section.sectionY);
        CompoundTag blockStates = new CompoundTag();
        sectionNbt.put("block_states", blockStates);
        for (ImmutableBlockState state : states) {
            palettes.add(state.getNbtToSave());
        }
        blockStates.put("palette", palettes);
        long[] storage = packed.storage();
        if (storage != null) {
            blockStates.put("data", new LongArrayTag(storage));
        }
        return sectionNbt;
    }

    @Nullable
    public static CESection deserialize(@NotNull CompoundTag sectionNbt) {
        return deserialize(sectionNbt, true);
    }

    @Nullable
    public static CESection deserialize(@NotNull CompoundTag sectionNbt, boolean copyStorage) {
        CompoundTag blockStates = sectionNbt.getCompound("block_states");
        if (blockStates == null) {
            return null;
        }
        ListTag palettes = blockStates.getList("palette");
        List<ImmutableBlockState> paletteEntries = new ArrayList<>(palettes.size());
        BlockRegistry<BlockDefinition> registry = (BlockRegistry<BlockDefinition>) BuiltInRegistries.BLOCK;
        for (Tag tag : palettes) {
            CompoundTag palette = (CompoundTag) tag;
            String id = palette.getString("id");
            CompoundTag data = palette.getCompound("properties");
            Key key;
            if (Config.handleInvalidBlock()) {
                String converted = Config.blockMappings().get(id);
                if (converted == null) {
                    key = Key.of(id);
                } else if (converted.isEmpty()) {
                    paletteEntries.add(EmptyBlockDefinition.STATE);
                    continue;
                } else {
                    key = Key.of(converted);
                }
            } else {
                key = Key.of(id);
            }
            BlockDefinition block = registry.getOrRegister(key, DefaultSectionSerializer::createInactiveBlock).value();
            try {
                paletteEntries.add(block.getBlockState(data));
            } catch (Throwable t) {
                Debugger.BLOCK.warn(() -> "Failed to deserialize block " + id + (data == null ? "" : data.getAsString()), t);
                paletteEntries.add(block.defaultState());
            }
        }
        long[] data = blockStates.getLongArray("data");
        PalettedContainer<ImmutableBlockState> palettedContainer = PalettedContainer.read(null, PalettedContainer.PaletteProvider.CUSTOM_BLOCK_STATE,
                paletteEntries, copyStorage && data != null ? data.clone() : data);
        return new CESection(sectionNbt.getByte("y"), palettedContainer);
    }

    private static InactiveBlockDefinition createInactiveBlock(Holder.Reference<BlockDefinition> holder) {
        Key id = holder.key().location();
        InactiveBlockDefinition block = new InactiveBlockDefinition(holder, id.isMinecraftNamespace() ? id : null);
        block.setBehavior(CraftEngine.instance().blockManager().getEmptyBlockBehavior());
        return block;
    }
}
