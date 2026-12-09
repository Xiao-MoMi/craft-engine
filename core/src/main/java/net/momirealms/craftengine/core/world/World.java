package net.momirealms.craftengine.core.world;

import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.context.ChainParameterSource;
import net.momirealms.craftengine.core.plugin.context.Context;
import net.momirealms.craftengine.core.plugin.context.ContextKey;
import net.momirealms.craftengine.core.plugin.context.SimpleContext;
import net.momirealms.craftengine.core.plugin.context.parameter.WorldParameterProvider;
import net.momirealms.craftengine.core.sound.SoundData;
import net.momirealms.craftengine.core.sound.SoundSource;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.chunk.Chunk;
import net.momirealms.craftengine.core.world.particle.ParticleData;
import net.momirealms.craftengine.core.world.particle.ParticleType;
import org.jetbrains.annotations.NotNull;

import javax.annotation.Nullable;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface World extends WorldAccessor, ChainParameterSource {

    @Override
    default <T> Optional<T> getParameter(ContextKey<T> key) {
        return WorldParameterProvider.INSTANCE.getOptionalParameter(key, this);
    }

    default CEWorld ceWorld() {
        return this.storageWorld();
    }

    CEWorld storageWorld();

    Object minecraftWorld();

    default Object platformWorld() {
        return minecraftWorld();
    }

    default Chunk getChunkIfLoaded(ChunkPos chunkPos) {
        return getChunkIfLoaded(chunkPos.x, chunkPos.z);
    }

    Chunk getChunkIfLoaded(int x, int z);

    ExistingBlock getBlock(int x, int y, int z);

    default ExistingBlock getBlock(final BlockPos pos) {
        return getBlock(pos.x(), pos.y(), pos.z());
    }

    String name();

    Key dimension();

    Path directory();

    UUID uuid();

    void dropItemNaturally(Position location, Item item);

    void dropExp(Position location, int amount);

    void playSound(Position location, Key sound, float volume, float pitch, SoundSource source);

    void playBlockSound(Position location, Key sound, float volume, float pitch);

    default void playBlockSound(Position location, Optional<SoundData> sound) {
        if (sound.isPresent()) {
            playBlockSound(location, sound.get());
        }
    }

    default void playBlockSound(Position location, SoundData data) {
        playBlockSound(location, data.id(), data.volume().get(), data.pitch().get());
    }

    void levelEvent(int id, BlockPos pos, int data);

    void spawnParticle(Position location, ParticleType particle, int count, double xOffset, double yOffset, double zOffset, double speed, @Nullable ParticleData extraData, @NotNull Context context);

    default void spawnParticle(Position location, ParticleType particle, int count, double xOffset, double yOffset, double zOffset, double speed, @Nullable ParticleData extraData) {
        spawnParticle(location, particle, count, xOffset, yOffset, zOffset, speed, extraData, SimpleContext.EMPTY);
    }

    long time();

    List<Player> getTrackedBy(ChunkPos pos);
}
