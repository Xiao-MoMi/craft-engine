package net.momirealms.craftengine.bukkit.compatibility.worldedit;

import com.sk89q.worldedit.extent.AbstractDelegateExtent;
import com.sk89q.worldedit.extent.Extent;
import com.sk89q.worldedit.function.operation.Operation;
import com.sk89q.worldedit.function.operation.RunContext;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.block.BaseBlock;
import com.sk89q.worldedit.world.block.BlockStateHolder;
import net.momirealms.craftengine.bukkit.plugin.injector.WorldStorageInjector;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.world.ChunkPos;
import net.momirealms.craftengine.core.world.chunk.CEChunk;
import org.enginehub.linbus.tree.LinCompoundTag;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashSet;
import java.util.Set;

final class WorldEditExtent extends AbstractDelegateExtent {
    private final CEWorld world;
    private final WorldEditIntegration integration;
    private final Set<ChunkPos> changed = new HashSet<>();
    @Nullable
    private RuntimeException failure;

    WorldEditExtent(Extent extent, CEWorld world, WorldEditIntegration integration) {
        super(extent);
        this.world = world;
        this.integration = integration;
    }

    @Override
    public <B extends BlockStateHolder<B>> boolean setBlock(BlockVector3 pos, B block) {
        int x = pos.x();
        int y = pos.y();
        int z = pos.z();
        CEChunk chunk = this.loadedChunk(x >> 4, z >> 4);
        ImmutableBlockState previous = chunk.getBlockState(x, y, z);
        ImmutableBlockState next = this.integration.customState(block.getBlockType());
        LinCompoundTag nbt = block instanceof BaseBlock base ? base.getNbt() : null;
        boolean snapshot = WorldEditBlockEntityData.isSnapshot(nbt);
        if (previous.isEmpty() && next == null && !snapshot) {
            return super.setBlock(pos, block);
        }

        BlockEntity removed = previous.hasBlockEntity() && (next == null || previous.owner() != next.owner()) ? chunk.getBlockEntity(new BlockPos(x, y, z), false) : null;
        boolean written = snapshot ? this.writeNative(pos, block.toImmutableState(), removed) : this.writeNative(pos, block, removed);
        // 原生写入会触发 CE 区段注入。相同方块状态的写入可能返回 false，但仍有库存需要恢复。
        boolean restored = snapshot && this.restore(chunk, pos, next, nbt);
        if (written || restored) {
            this.changed.add(chunk.chunkPos);
            return true;
        }
        return false;
    }

    private <B extends BlockStateHolder<B>> boolean writeNative(BlockVector3 pos, B block, @Nullable BlockEntity removed) {
        if (removed == null) {
            return super.setBlock(pos, block);
        }
        return WorldStorageInjector.replaceEditedEntity(removed, () -> super.setBlock(pos, block));
    }

    private CEChunk loadedChunk(int x, int z) {
        CEChunk chunk = this.world.getChunkAtIfLoaded(x, z);
        if (chunk == null || chunk.chunkAccess() == null) {
            ((org.bukkit.World) this.world.world().platformWorld()).getChunkAt(x, z);
            chunk = this.world.getChunkAtIfLoaded(x, z);
            if (chunk == null || chunk.chunkAccess() == null) {
                throw new IllegalStateException("CraftEngine chunk unavailable in " + this.world.name() + " at " + x + ", " + z);
            }
        }
        return chunk;
    }

    private boolean restore(CEChunk chunk, BlockVector3 pos, @Nullable ImmutableBlockState state, LinCompoundTag snapshot) {
        if (state == null || !state.hasBlockEntity() || chunk.getBlockState(pos.x(), pos.y(), pos.z()) != state || !WorldEditBlockEntityData.matches(snapshot, state)) {
            return false;
        }
        BlockEntity entity;
        try {
            entity = WorldEditBlockEntityData.restore(snapshot, state, new BlockPos(pos.x(), pos.y(), pos.z()));
        } catch (IOException | RuntimeException e) {
            this.recordFailure(new IllegalStateException("Cannot restore " + state.owner().value().id() + " in " + this.world.name() + " at " + pos, e));
            return false;
        }
        chunk.removeBlockEntity(entity.pos);
        chunk.addBlockEntity(entity);
        chunk.setUnsaved(true);
        return true;
    }

    @Override
    protected Operation commitBefore() {
        // WE 先构造整个提交操作链，再把缓冲的方块写入下游。此时 changed 仍可能为空。
        return new Operation() {
            @Nullable
            @Override
            public Operation resume(RunContext run) {
                WorldEditExtent.this.finish();
                return null;
            }

            @Override
            public void cancel() {
                WorldEditExtent.this.finish();
            }
        };
    }

    private void finish() {
        for (ChunkPos pos : this.changed) {
            CEChunk chunk = this.world.getChunkAtIfLoaded(pos);
            if (chunk == null || !chunk.isUnsaved()) {
                continue;
            }
            chunk.setUnsaved(false);
            try {
                this.world.worldDataStorage().writeChunkAt(pos, chunk);
            } catch (IOException e) {
                chunk.setUnsaved(true);
                this.recordFailure(new UncheckedIOException("Cannot save WorldEdit changes in " + this.world.name() + " at " + pos, e));
            } catch (RuntimeException e) {
                chunk.setUnsaved(true);
                this.recordFailure(e);
            }
        }
        this.changed.clear();
        if (this.failure != null) {
            RuntimeException cause = this.failure;
            this.failure = null;
            throw cause;
        }
    }

    private void recordFailure(RuntimeException cause) {
        if (this.failure == null) {
            this.failure = cause;
        } else if (this.failure != cause) {
            this.failure.addSuppressed(cause);
        }
    }
}
