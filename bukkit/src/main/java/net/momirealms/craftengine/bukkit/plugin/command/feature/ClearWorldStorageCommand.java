package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.momirealms.craftengine.bukkit.plugin.command.parser.WorldParser;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.parser.EnumParser;
import net.momirealms.craftengine.core.world.chunk.storage.StorageType;

public final class ClearWorldStorageCommand extends WorldStorageCommand {

    public ClearWorldStorageCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder.required("world", WorldParser.INSTANCE)
                .required("type", EnumParser.enumParser(StorageType.class), (context, input) -> suggestStorageTypes())
                .handler(context -> this.start(context, "cleanup of", job -> {
                    if (job.requested.requiresWorldChunk()) {
                        job.process(job.requested, pos -> job.update(pos, null));
                    } else {
                        job.maintenance.clearFiles(job.directory, job.requested, job::check, (file, error) -> this.plugin().logger().warn("Failed to delete " + file, error));
                    }
                    return null;
                }));
    }

    @Override
    public String getFeatureID() {
        return "clear_world_storage";
    }
}
