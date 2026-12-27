package net.momirealms.craftengine.bukkit.plugin.command.debug;

import com.google.gson.JsonElement;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.parser.NumberParser;

public final class DebugInternalBlockStateCommand extends BukkitCommandFeature {

    public DebugInternalBlockStateCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .required("id", NumberParser.integerParser(0))
                .handler(context -> {
                    int id = context.get("id");
                    CommandSourceStack source = context.source();
                    JsonElement json = plugin().blockManager().modBlockStates().get(id);
                    if (json == null) {
                        source.sendMessage(DebugCommandOutput.error("No custom block state is mapped to craftengine:custom_" + id));
                        return;
                    }
                    int registryId = id + plugin().blockManager().vanillaBlockStateCount();
                    ImmutableBlockState state = plugin().blockManager().getImmutableBlockStateUnsafe(registryId);
                    source.sendMessage(DebugCommandOutput.title("Internal Block State"));
                    source.sendMessage(DebugCommandOutput.value("Internal ID", "craftengine:custom_" + id));
                    source.sendMessage(DebugCommandOutput.value("Registry ID", registryId));
                    source.sendMessage(DebugCommandOutput.value("Custom Block", state.owner().value().id().asString()));
                    source.sendMessage(DebugCommandOutput.value("Properties", state.getPropertiesAsString()));
                    source.sendMessage(DebugCommandOutput.value("Visual State", state.visualBlockState().getAsString()));
                });
    }

    @Override
    public String getFeatureID() {
        return "debug_internal_block_state";
    }
}
