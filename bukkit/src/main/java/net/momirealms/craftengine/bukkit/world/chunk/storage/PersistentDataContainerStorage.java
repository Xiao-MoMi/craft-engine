package net.momirealms.craftengine.bukkit.world.chunk.storage;

import net.momirealms.craftengine.bukkit.world.chunk.BukkitChunkAccess;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.world.ChunkPos;
import net.momirealms.craftengine.core.world.World;
import net.momirealms.craftengine.core.world.WorldSettings;
import net.momirealms.craftengine.core.world.chunk.CEChunk;
import net.momirealms.craftengine.core.world.chunk.Chunk;
import net.momirealms.craftengine.core.world.chunk.serialization.DefaultChunkSerializer;
import net.momirealms.craftengine.core.world.chunk.storage.ChunkFactory;
import net.momirealms.craftengine.core.world.chunk.storage.StorageType;
import net.momirealms.craftengine.core.world.chunk.storage.WorldDataStorage;
import net.momirealms.sparrow.nbt.CompoundTag;
import net.momirealms.sparrow.nbt.NBT;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.util.Objects;

public class PersistentDataContainerStorage implements WorldDataStorage {
    public static final NamespacedKey CHUNK_KEY = Objects.requireNonNull(NamespacedKey.fromString("craftengine:chunk_data"));
    public static final NamespacedKey WORLD_SETTINGS_KEY = Objects.requireNonNull(NamespacedKey.fromString("craftengine:world_settings"));

    private final ChunkFactory chunkFactory;
    private final World world;

    public PersistentDataContainerStorage(World world, ChunkFactory chunkFactory) {
        this.chunkFactory = chunkFactory;
        this.world = world;
    }

    @Override
    public StorageType storageType() {
        return StorageType.PDC;
    }

    @Override
    public WorldSettings readSettings() throws IOException {
        org.bukkit.World bukkitWorld = (org.bukkit.World) world.platformWorld();
        byte[] bytes = bukkitWorld.getPersistentDataContainer().get(WORLD_SETTINGS_KEY, PersistentDataType.BYTE_ARRAY);
        if (bytes == null) {
            return new WorldSettings(new CompoundTag());
        }
        return new WorldSettings(Objects.requireNonNull(NBT.fromBytes(bytes)));
    }

    @Override
    public void writeSettings(WorldSettings settings) throws IOException {
        org.bukkit.World bukkitWorld = (org.bukkit.World) world.platformWorld();
        bukkitWorld.getPersistentDataContainer().set(WORLD_SETTINGS_KEY, PersistentDataType.BYTE_ARRAY, NBT.toBytes(settings.tag()));
    }

    @Override
    @NotNull
    public CEChunk readChunkAt(@NotNull CEWorld world, @NotNull ChunkPos pos, @Nullable Chunk chunkAccess) throws IOException {
        if (chunkAccess == null) {
            return this.chunkFactory.create(world, pos);
        }
        BukkitChunkAccess access = (BukkitChunkAccess) chunkAccess;
        PersistentDataContainer pdc = access.getPersistentDataContainer();
        byte[] bytes = pdc.get(CHUNK_KEY, PersistentDataType.BYTE_ARRAY);
        if (bytes == null) {
            return this.chunkFactory.create(world, pos);
        }
        return DefaultChunkSerializer.deserialize(this.chunkFactory, world, pos, decode(bytes), false);
    }

    @Override
    public void writeChunkAt(@NotNull ChunkPos pos, @NotNull CEChunk chunk) throws IOException {
        BukkitChunkAccess chunkAccess = (BukkitChunkAccess) chunk.chunkAccess();
        if (chunkAccess == null) {
            return;
        }
        CompoundTag nbt = DefaultChunkSerializer.serialize(chunk);
        PersistentDataContainer pdc = chunkAccess.getPersistentDataContainer();
        setPdc(pdc, nbt);
    }

    @Override
    @Nullable
    public CompoundTag readChunkTagAt(@NotNull ChunkPos pos) throws IOException {
        org.bukkit.World bukkitWorld = (org.bukkit.World) this.world.platformWorld();
        PersistentDataContainer pdc = bukkitWorld.getChunkAt(pos.x, pos.z).getPersistentDataContainer();
        byte[] bytes = pdc.get(CHUNK_KEY, PersistentDataType.BYTE_ARRAY);
        return bytes == null ? null : decode(bytes);
    }

    public static CompoundTag decode(byte[] bytes) throws IOException {
        try (DataInputStream dis = new DataInputStream(new ByteArrayInputStream(bytes))) {
            return NBT.readCompound(dis, false);
        }
    }

    @Override
    public void writeChunkTagAt(@NotNull ChunkPos pos, @Nullable CompoundTag nbt) throws IOException {
        org.bukkit.World bukkitWorld = (org.bukkit.World) this.world.platformWorld();
        PersistentDataContainer pdc = bukkitWorld.getChunkAt(pos.x, pos.z).getPersistentDataContainer();
        setPdc(pdc, nbt);
    }

    private void setPdc(@NotNull PersistentDataContainer pdc, @Nullable CompoundTag nbt) throws IOException {
        if (nbt == null) {
            pdc.remove(CHUNK_KEY);
        } else {
            pdc.set(CHUNK_KEY, PersistentDataType.BYTE_ARRAY, encode(nbt));
        }
    }

    public static byte[] encode(CompoundTag nbt) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (DataOutputStream dos = new DataOutputStream(bos)) {
            NBT.writeCompound(nbt, dos, false);
        }
        return bos.toByteArray();
    }

    @Override
    public void clearChunkAt(@NotNull ChunkPos pos) {
        // pdc doesn't need this as the data is cleared together with vanilla chunks
    }

    @Override
    public void flush() {
    }

    @Override
    public void close() throws IOException {
    }
}
