package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.momirealms.craftengine.bukkit.plugin.command.parser.WorldParser;
import net.momirealms.craftengine.bukkit.world.BukkitStorageAdaptor;
import net.momirealms.craftengine.bukkit.world.chunk.storage.PersistentDataContainerStorage;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.parser.EnumParser;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.world.chunk.storage.ChunkFactory;
import net.momirealms.craftengine.core.world.chunk.storage.LinearRegionFileStorage;
import net.momirealms.craftengine.core.world.chunk.storage.MCARegionFileStorage;
import net.momirealms.craftengine.core.world.chunk.storage.StorageMaintenance;
import net.momirealms.craftengine.core.world.chunk.storage.StorageType;
import net.momirealms.craftengine.core.world.chunk.storage.WorldDataStorage;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;

public final class MigrateWorldStorageCommand extends WorldStorageCommand {

    public MigrateWorldStorageCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder.required("world", WorldParser.INSTANCE)
                .required("direction", EnumParser.enumParser(Direction.class))
                .required("type", EnumParser.enumParser(StorageType.class), (context, input) -> suggestStorageTypes())
                .handler(context -> {
                    Direction direction = context.get("direction");
                    this.start(context, "migration " + direction.name().toLowerCase(Locale.ROOT), job -> {
                        job.maintenance.migrate(job.active, this.open(job), direction == Direction.FROM, job, job::process);
                        return direction == Direction.TO && job.maintenance.hasChanges() ? job.requested : null;
                    });
                });
    }

    private WorldDataStorage open(Job job) throws IOException {
        Path folder = job.directory.resolve(CEWorld.REGION_DIRECTORY);
        StorageMaintenance.checkDirectory(folder, true);
        ChunkFactory factory = VersionHelper.hasFoliaPatch ? BukkitStorageAdaptor.FOLIA_FACTORY : BukkitStorageAdaptor.BUKKIT_FACTORY;
        return switch (job.requested) {
            case MCA -> new MCARegionFileStorage(folder, factory);
            case LINEAR -> new LinearRegionFileStorage(folder, factory);
            case PDC -> new PersistentDataContainerStorage(job.storageWorld.world(), factory);
            case NONE -> throw new IllegalArgumentException("Cannot migrate nonpersistent storage.");
        };
    }

    @Override
    public String getFeatureID() {
        return "migrate_world_storage";
    }

    public enum Direction {
        FROM,
        TO
    }
}
