package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.bukkit.util.LevelUtils;
import net.momirealms.craftengine.bukkit.world.BukkitWorldManager;
import net.momirealms.craftengine.bukkit.world.chunk.storage.PersistentDataContainerStorage;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.CommandContext;
import net.momirealms.craftengine.core.plugin.command.CommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.Suggestion;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.world.ChunkPos;
import net.momirealms.craftengine.core.world.chunk.storage.StorageMaintenance;
import net.momirealms.craftengine.core.world.chunk.storage.StorageType;
import net.momirealms.craftengine.core.world.chunk.storage.WorldDataStorage;
import net.momirealms.craftengine.proxy.minecraft.world.level.chunk.ChunkAccessProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.chunk.LevelChunkProxy;
import net.momirealms.sparrow.nbt.CompoundTag;
import org.bukkit.World;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Function;

abstract class WorldStorageCommand extends BukkitCommandFeature {

    WorldStorageCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    static List<Suggestion> suggestStorageTypes() {
        List<Suggestion> suggestions = new ArrayList<>(2);
        for (StorageType type : StorageType.values()) {
            if (type != Config.chunkStorageType() && type != StorageType.NONE) {
                suggestions.add(Suggestion.suggestion(type.name().toLowerCase(Locale.ROOT)));
            }
        }
        return suggestions;
    }

    final void start(CommandContext context, String action, Operation operation) {
        if (!VersionHelper.hasPaperPatch) {
            context.fail(Component.text("Storage maintenance requires Paper or Folia."));
            return;
        }
        StorageMaintenance maintenance;
        try {
            maintenance = StorageMaintenance.acquire();
        } catch (IllegalStateException busy) {
            context.fail(Component.text(busy.getMessage()));
            return;
        }
        boolean started = false;
        try {
            Job job = new Job(maintenance, context.get("world"), context.get("type"));
            CommandSourceStack source = context.source();
            Thread.ofPlatform().name("craftengine-storage-maintenance").daemon().start(() -> job.run(source, action, operation));
            started = true;
        } catch (IllegalStateException rejected) {
            context.fail(Component.text(rejected.getMessage()));
        } catch (RuntimeException error) {
            this.plugin().logger().warn("Cannot start storage maintenance", error);
            context.fail(Component.text("Cannot start storage maintenance. See the server log."));
        } finally {
            if (!started) {
                maintenance.close();
            }
        }
    }

    @FunctionalInterface
    interface Operation {

        @Nullable
        StorageType run(Job job) throws IOException, InterruptedException;
    }

    final class Job implements StorageMaintenance.ChunkData {
        final StorageMaintenance maintenance;
        final StorageType requested;
        final WorldDataStorage active;
        final CEWorld storageWorld;
        final Path directory;
        private final World world;
        private final String name;
        private final UUID id;
        private volatile boolean pdcChanged;

        private Job(StorageMaintenance maintenance, World world, StorageType requested) {
            this.maintenance = maintenance;
            this.world = world;
            this.requested = requested;
            this.name = world.getName();
            this.id = world.getUID();
            this.storageWorld = BukkitWorldManager.instance().getStorageWorld(world);
            if (this.storageWorld == null || Config.isBlacklistedWorld(this.name)) {
                throw new IllegalStateException("Storage is not enabled for world " + this.name);
            }
            this.directory = this.storageWorld.world().directory();
            this.active = StorageMaintenance.validate(this.storageWorld.worldDataStorage(), this.directory, Config.chunkStorageType(), requested);
            this.check();
        }

        void check() {
            if (plugin().isDisabled() || plugin().isReloading() || BukkitWorldManager.instance().getWorld(this.id) != this.storageWorld.world()
                    || this.storageWorld.world().storageWorld() != this.storageWorld || Config.chunkStorageType() != this.active.storageType()
                    || Config.isBlacklistedWorld(this.name)) {
                throw new IllegalStateException("World " + this.name + " is unavailable or its storage configuration changed.");
            }
        }

        private void run(CommandSourceStack source, String action, Operation operation) {
            String description = "Storage " + action + " " + this.requested + " in world " + this.name;
            try {
                this.check();
                if (this.requested.requiresWorldChunk() || this.active.storageType().requiresWorldChunk()) {
                    StorageMaintenance.checkDirectory(this.directory.resolve("region"), true);
                }
                this.report(source, description + " started.");
                StorageType hint = operation.run(this);
                this.check();
                if (Thread.currentThread().isInterrupted() || !this.maintenance.successful()) {
                    this.report(source, description + " incomplete. " + this.maintenance.summary());
                    return;
                }
                String message = description + " finished. " + this.maintenance.summary();
                if (this.pdcChanged) {
                    message += " The server saves PDC changes. Wait for the world save to finish before switching storage types.";
                }
                if (hint != null) {
                    message += " Switch chunk-system.storage-type to '" + hint.name().toLowerCase(Locale.ROOT) + "' and restart the server.";
                }
                this.report(source, message);
            } catch (Throwable error) {
                if (error instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                plugin().logger().warn(description + " failed", error);
                String progress = this.maintenance.checked() == 0 ? "" : ". " + this.maintenance.summary();
                this.report(source, description + " failed. " + error.getMessage() + progress);
            } finally {
                this.maintenance.close();
            }
        }

        private void report(CommandSourceStack source, String message) {
            plugin().logger().info(message);
            if (!plugin().isDisabled()) {
                try {
                    runForSender(source, () -> source.sendMessage(message));
                } catch (RuntimeException error) {
                    plugin().logger().warn("Cannot deliver storage maintenance feedback", error);
                }
            }
        }

        void process(StorageType type, StorageMaintenance.ChunkOperation operation) throws IOException, InterruptedException {
            List<ChunkPos> regions = StorageMaintenance.regions(this.directory, type);
            this.maintenance.process(regions, pos -> {
                this.check();
                return operation.apply(pos);
            }, this::checkProgress, (pos, error) -> plugin().logger().warn("Storage operation failed in " + this.name + " at " + pos, error));
        }

        private void checkProgress() {
            this.check();
            long checked = this.maintenance.checked();
            if (checked != 0 && checked % 1024 == 0) {
                plugin().logger().info("Storage maintenance progress for " + this.name + ". " + this.maintenance.summary());
            }
        }

        @Nullable
        @Override
        public CompoundTag read(ChunkPos pos) throws IOException {
            byte[] bytes = this.withChunk(pos, chunk -> {
                if (chunk == null) {
                    return null;
                }
                PersistentDataContainer pdc = ChunkAccessProxy.INSTANCE.getPersistentDataContainer(chunk);
                return pdc.get(PersistentDataContainerStorage.CHUNK_KEY, PersistentDataType.BYTE_ARRAY);
            });
            return bytes == null ? null : PersistentDataContainerStorage.decode(bytes);
        }

        @Override
        public void write(ChunkPos pos, CompoundTag tag) throws IOException {
            this.update(pos, PersistentDataContainerStorage.encode(tag));
        }

        boolean update(ChunkPos pos, byte @Nullable [] bytes) {
            return this.withChunk(pos, chunk -> {
                if (chunk == null) {
                    if (bytes == null) {
                        return false;
                    }
                    throw new IllegalStateException("Cannot write PDC data to a missing chunk at " + pos);
                }
                PersistentDataContainer pdc = ChunkAccessProxy.INSTANCE.getPersistentDataContainer(chunk);
                if (bytes == null) {
                    if (!pdc.has(PersistentDataContainerStorage.CHUNK_KEY, PersistentDataType.BYTE_ARRAY)) {
                        return false;
                    }
                    pdc.remove(PersistentDataContainerStorage.CHUNK_KEY);
                } else {
                    pdc.set(PersistentDataContainerStorage.CHUNK_KEY, PersistentDataType.BYTE_ARRAY, bytes);
                }
                if (VersionHelper.isOrAbove1_21_2) {
                    LevelChunkProxy.INSTANCE.markUnsaved(chunk);
                } else {
                    ChunkAccessProxy.INSTANCE.setUnsaved(chunk, true);
                }
                this.pdcChanged = true;
                return true;
            });
        }

        @Nullable
        private <T> T withChunk(ChunkPos pos, Function<Object, T> action) {
            Executor owner = task -> plugin().scheduler().platform().run(task, this.world, pos.x, pos.z);
            return this.maintenance.withChunk(owner, () -> this.world.getChunkAtAsync(pos.x, pos.z, false), loaded -> {
                if (loaded == null) {
                    return action.apply(null);
                }
                Object current = LevelUtils.getMinecraftChunk(loaded);
                if (current == null) {
                    throw new IllegalStateException("Chunk unloaded during storage maintenance at " + pos);
                }
                return action.apply(current);
            }, this::check);
        }
    }
}
