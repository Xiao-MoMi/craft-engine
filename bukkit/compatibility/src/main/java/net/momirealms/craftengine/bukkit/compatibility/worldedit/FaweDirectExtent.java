package net.momirealms.craftengine.bukkit.compatibility.worldedit;

import com.fastasyncworldedit.core.extent.HistoryExtent;
import com.fastasyncworldedit.core.history.changeset.AbstractChangeSet;
import com.fastasyncworldedit.core.nbt.FaweCompoundTag;
import com.sk89q.worldedit.extent.Extent;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.block.BaseBlock;
import com.sk89q.worldedit.world.block.BlockStateHolder;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.momirealms.craftengine.bukkit.plugin.injector.WorldStorageInjector;
import net.momirealms.craftengine.bukkit.world.BukkitWorld;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.ChunkPos;
import net.momirealms.craftengine.core.world.chunk.CEChunk;
import net.momirealms.craftengine.core.world.chunk.InjectedStorage;
import net.momirealms.craftengine.proxy.minecraft.world.level.chunk.ChunkAccessProxy;
import org.enginehub.linbus.tree.LinCompoundTag;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

final class FaweDirectExtent extends FastAsyncWorldEditDelegate {
    private final Map<ChunkPos, DirectChunk> changed = new ConcurrentHashMap<>();

    FaweDirectExtent(Extent extent, BukkitWorld world) {
        super(extent, world, null);
    }

    @Override
    public Extent enableHistory(AbstractChangeSet history) {
        return new HistoryExtent(this, history);
    }

    @Override
    public <B extends BlockStateHolder<B>> boolean setBlock(BlockVector3 pos, B block) {
        return this.onOwner(pos.x() >> 4, pos.z() >> 4, () -> this.write(pos, block));
    }

    @Override
    public <B extends BlockStateHolder<B>> boolean setBlock(int x, int y, int z, B block) {
        return this.setBlock(BlockVector3.at(x, y, z), block);
    }

    private <B extends BlockStateHolder<B>> boolean write(BlockVector3 pos, B block) {
        int x = pos.x();
        int y = pos.y();
        int z = pos.z();
        if (super.world.worldHeight().isOutsideBuildHeight(y)) {
            return super.setBlock(pos, block);
        }

        CEChunk chunk = this.loadedChunk(x >> 4, z >> 4);
        ImmutableBlockState previous = chunk.getBlockState(x, y, z);
        int ordinal = block.getOrdinal();
        ImmutableBlockState next = customState(ordinal);
        LinCompoundTag nbt = block instanceof BaseBlock base ? base.getNbt() : null;
        boolean snapshot = WorldEditBlockEntityData.isSnapshot(nbt);
        if (previous.isEmpty() && next == null && !snapshot) {
            return super.setBlock(pos, block);
        }

        BlockEntity removed = null;
        if (previous.hasBlockEntity() && (next == null || previous.owner() != next.owner())) {
            removed = chunk.getBlockEntity(BlockPos.asLong(x, y, z));
        }
        boolean written = snapshot ? this.writeNative(pos, block.toImmutableState(), removed) : this.writeNative(pos, block, removed);
        // WNA 写入相同状态会返回 false，此时仍可能只需替换容器内容。
        if (!written && (!snapshot || this.getExtent().getBlock(pos).getOrdinal() != ordinal)) {
            return false;
        }

        DirectChunk edits = this.changed.computeIfAbsent(chunk.chunkPos, key -> new DirectChunk());
        LinCompoundTag pending = edits.takeTile(x, y, z);
        boolean updated = this.applyDirectBlock(chunk, x, y, z, snapshot ? nbt : pending);
        edits.dirty |= written || updated;
        return true;
    }

    private <B extends BlockStateHolder<B>> boolean writeNative(BlockVector3 pos, B block, @Nullable BlockEntity removed) {
        if (removed == null) {
            return super.setBlock(pos, block);
        }
        return WorldStorageInjector.replaceEditedEntity(removed, () -> super.setBlock(pos, block));
    }

    @Override
    public boolean tile(int x, int y, int z, FaweCompoundTag tile) {
        LinCompoundTag snapshot = tile == null ? null : tile.linTag();
        if (!WorldEditBlockEntityData.isSnapshot(snapshot)) {
            return super.tile(x, y, z, tile);
        }
        if (super.world.worldHeight().isOutsideBuildHeight(y)) {
            return false;
        }
        int chunkX = x >> 4;
        int chunkZ = z >> 4;
        return this.onOwner(chunkX, chunkZ, () -> {
            CEChunk chunk = this.loadedChunk(chunkX, chunkZ);
            DirectChunk edits = this.changed.computeIfAbsent(chunk.chunkPos, key -> new DirectChunk());
            // FAWE 回放历史时先写实体快照，目标方块尚未就位时等到 setBlock 再恢复。
            ImmutableBlockState state = customState(this.getExtent().getBlock(x, y, z).getOrdinal());
            if (state != null && state.hasBlockEntity() && WorldEditBlockEntityData.matches(snapshot, state)) {
                edits.dirty |= this.applyDirectBlock(chunk, x, y, z, snapshot);
            } else {
                edits.putTile(x, y, z, snapshot);
            }
            return true;
        });
    }

    private boolean applyDirectBlock(CEChunk chunk, int x, int y, int z, @Nullable LinCompoundTag tile) {
        Object[] sections = ChunkAccessProxy.INSTANCE.getSections(chunk.chunkAccess().minecraftChunk());
        int section = chunk.sectionIndex(y >> 4);
        InjectedStorage holder = bindSection(chunk, sections, section);
        int index = FaweChunkProcessor.chunkIndex(x, y & 15, z);
        return this.applyBlock(sections[section], holder, index, holder.section().getBlockState(index), tile, null);
    }

    @Override
    void finishChanges() {
        for (Map.Entry<ChunkPos, DirectChunk> entry : this.changed.entrySet()) {
            if (!entry.getValue().dirty) {
                continue;
            }
            ChunkPos pos = entry.getKey();
            try {
                this.onOwner(pos.x, pos.z, () -> {
                    this.saveChunk(this.loadedChunk(pos.x, pos.z));
                    return null;
                });
            } catch (RuntimeException e) {
                this.recordFailure(e);
            }
        }
        this.changed.clear();
    }

    private static final class DirectChunk {
        @Nullable
        private Int2ObjectMap<LinCompoundTag> tiles;
        private boolean dirty;

        private void putTile(int x, int y, int z, LinCompoundTag tile) {
            if (this.tiles == null) {
                this.tiles = new Int2ObjectOpenHashMap<>();
            }
            this.tiles.put(FaweChunkProcessor.chunkIndex(x, y, z), tile);
        }

        @Nullable
        private LinCompoundTag takeTile(int x, int y, int z) {
            return this.tiles == null ? null : this.tiles.remove(FaweChunkProcessor.chunkIndex(x, y, z));
        }
    }
}
