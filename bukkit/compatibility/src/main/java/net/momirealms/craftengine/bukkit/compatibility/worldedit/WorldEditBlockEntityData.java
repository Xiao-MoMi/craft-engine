package net.momirealms.craftengine.bukkit.compatibility.worldedit;

import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.sparrow.nbt.CompoundTag;
import net.momirealms.sparrow.nbt.NBT;
import org.enginehub.linbus.tree.LinByteArrayTag;
import org.enginehub.linbus.tree.LinCompoundTag;
import org.enginehub.linbus.tree.LinStringTag;
import org.enginehub.linbus.tree.LinTagType;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;

final class WorldEditBlockEntityData {
    private static final String ID = "craftengine:block_entity";
    private static final String BLOCK = "block";
    private static final String DATA = "data";

    private WorldEditBlockEntityData() {
    }

    static boolean isSnapshot(@Nullable LinCompoundTag tag) {
        LinStringTag id = tag == null ? null : tag.findTag("id", LinTagType.stringTag());
        return id != null && ID.equals(id.value());
    }

    static LinCompoundTag snapshot(BlockEntity entity) {
        CompoundTag data = new CompoundTag();
        entity.saveCustomData(data);
        try {
            return LinCompoundTag.builder()
                    .putString("id", ID)
                    .putString(BLOCK, entity.blockState().owner().value().id().asString())
                    .putByteArray(DATA, NBT.toBytes(data))
                    .putInt("x", entity.pos.x()).putInt("y", entity.pos.y()).putInt("z", entity.pos.z())
                    .build();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot copy block entity at " + entity.pos, e);
        }
    }

    static BlockEntity restore(LinCompoundTag snapshot, ImmutableBlockState state, BlockPos pos) throws IOException {
        LinByteArrayTag bytes = snapshot.getTag(DATA, LinTagType.byteArrayTag());
        CompoundTag data = NBT.fromBytes(bytes.value());
        if (data == null) {
            throw new IOException("Empty CraftEngine block entity data");
        }
        BlockEntity entity = new BlockEntity(pos, state);
        entity.loadCustomData(data);
        return entity;
    }

    static boolean matches(LinCompoundTag snapshot, ImmutableBlockState state) {
        LinStringTag block = snapshot.findTag(BLOCK, LinTagType.stringTag());
        return block != null && block.value().equals(state.owner().value().id().asString());
    }
}
