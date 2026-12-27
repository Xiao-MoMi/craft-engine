package net.momirealms.craftengine.bukkit.plugin.command.debug;

import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.bukkit.plugin.injector.WorldStorageInjector;
import net.momirealms.craftengine.bukkit.util.LevelUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.proxy.minecraft.world.level.chunk.ChunkAccessProxy;
import org.bukkit.Chunk;

public final class DebugIsSectionInjectedCommand extends BukkitCommandFeature {

    public DebugIsSectionInjectedCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .playerOnly()
                .handler(context -> {
                    CommandSourceStack source = context.source();
                    Chunk chunk = LocationUtils.toLocation(source.position()).getChunk();
                    Object levelChunk = LevelUtils.getMinecraftChunk(chunk);
                    Object[] sections = ChunkAccessProxy.INSTANCE.getSections(levelChunk);
                    int i = 0;
                    source.sendMessage(DebugCommandOutput.title("Injected Chunk Sections"));
                    source.sendMessage(DebugCommandOutput.value("Chunk", chunk.getX() + ", " + chunk.getZ()));
                    for (Object section : sections) {
                        source.sendMessage(DebugCommandOutput.status("Section #" + i, WorldStorageInjector.isSectionInjected(section)));
                        i++;
                    }
                });
    }

    @Override
    public String getFeatureID() {
        return "debug_is_section_injected";
    }
}
