package net.momirealms.craftengine.bukkit.plugin.command.debug;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.momirealms.craftengine.bukkit.plugin.command.TargetCommand;
import net.momirealms.craftengine.bukkit.plugin.injector.WorldStorageInjector;
import net.momirealms.craftengine.bukkit.util.LevelUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import net.momirealms.craftengine.proxy.minecraft.world.level.chunk.ChunkAccessProxy;
import org.bukkit.Chunk;
import org.bukkit.Location;

import java.util.ArrayList;
import java.util.List;

public final class DebugIsSectionInjectedCommand extends TargetCommand {

    public DebugIsSectionInjectedCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .playerOnly()
                .handler(context -> {
                    Location location = LocationUtils.toLocation(context.source().position());
                    this.runAt(context, location, () -> {
                        Chunk chunk = location.getChunk();
                        Object levelChunk = LevelUtils.getMinecraftChunk(chunk);
                        if (levelChunk == null) {
                            return Outcome.failure(MessageConstants.COMMAND_CHUNK_NOT_LOADED);
                        }
                        Object[] sections = ChunkAccessProxy.INSTANCE.getSections(levelChunk);
                        List<Component> output = new ArrayList<>(sections.length + 2);
                        output.add(DebugCommandOutput.title("Injected Chunk Sections"));
                        output.add(DebugCommandOutput.value("Chunk", chunk.getX() + ", " + chunk.getZ()));
                        for (int i = 0; i < sections.length; i++) {
                            output.add(DebugCommandOutput.status("Section #" + i, WorldStorageInjector.isSectionInjected(sections[i])));
                        }
                        return Outcome.success(Component.join(JoinConfiguration.newlines(), output));
                    });
                });
    }

    @Override
    public String getFeatureID() {
        return "debug_is_section_injected";
    }
}
