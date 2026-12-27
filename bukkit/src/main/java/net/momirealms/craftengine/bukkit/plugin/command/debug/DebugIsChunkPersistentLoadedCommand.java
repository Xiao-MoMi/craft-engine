package net.momirealms.craftengine.bukkit.plugin.command.debug;

import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.util.VersionHelper;
import org.bukkit.Chunk;

public final class DebugIsChunkPersistentLoadedCommand extends BukkitCommandFeature {

    public DebugIsChunkPersistentLoadedCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .playerOnly()
                .handler(context -> {
                    CommandSourceStack source = context.source();
                    if (VersionHelper.hasFoliaPatch) {
                        source.sendMessage(DebugCommandOutput.error("Persistent chunk state is unavailable on Folia"));
                        return;
                    }
                    Chunk chunk = LocationUtils.toLocation(source.position()).getChunk();
                    source.sendMessage(DebugCommandOutput.title("Persistent Chunk"));
                    source.sendMessage(DebugCommandOutput.value("Chunk", chunk.getX() + ", " + chunk.getZ()));
                    source.sendMessage(DebugCommandOutput.status("Force loaded", chunk.isForceLoaded()));
                });
    }

    @Override
    public String getFeatureID() {
        return "debug_is_chunk_persistent_loaded";
    }
}
