package net.momirealms.craftengine.core.world.chunk.storage;

import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.world.ChunkPos;
import net.momirealms.craftengine.core.world.WorldSettings;
import net.momirealms.craftengine.core.world.chunk.CEChunk;
import net.momirealms.craftengine.core.world.chunk.Chunk;
import net.momirealms.sparrow.nbt.CompoundTag;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

public interface WorldDataStorage extends AutoCloseable {

    default StorageType storageType() {
        return StorageType.NONE;
    }

    WorldSettings readSettings() throws IOException;

    void writeSettings(WorldSettings settings) throws IOException;

    default CEChunk readNewChunkAt(CEWorld world, ChunkPos pos) throws IOException {
        this.clearChunkAt(pos);
        return this.readChunkAt(world, pos, null);
    }

    @NotNull
    CEChunk readChunkAt(@NotNull CEWorld world, @NotNull ChunkPos pos, @Nullable Chunk chunkAccess) throws IOException;

    default void preloadChunkAt(@NotNull CEWorld world, @NotNull ChunkPos pos, @Nullable Chunk chunkAccess) throws IOException {
    }

    @Nullable
    CompoundTag readChunkTagAt(@NotNull ChunkPos pos) throws IOException;

    void writeChunkAt(@NotNull ChunkPos pos, @NotNull CEChunk chunk) throws IOException;

    default void writeChunkSnapshot(@NotNull CEChunk chunk) throws IOException {
        this.writeChunkAt(chunk.chunkPos(), chunk);
    }

    default void awaitWriteCapacity() {
    }

    void writeChunkTagAt(@NotNull ChunkPos pos, @Nullable CompoundTag nbt) throws IOException;

    void clearChunkAt(@NotNull ChunkPos pos) throws IOException;

    void flush() throws IOException;

    @Override
    void close() throws IOException;
}
