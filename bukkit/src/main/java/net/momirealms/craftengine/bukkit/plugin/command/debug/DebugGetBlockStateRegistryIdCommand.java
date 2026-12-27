package net.momirealms.craftengine.bukkit.plugin.command.debug;

import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.core.block.BlockStateWrapper;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.parser.StringParser;

public final class DebugGetBlockStateRegistryIdCommand extends BukkitCommandFeature {

    public DebugGetBlockStateRegistryIdCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .required("state", StringParser.GREEDY)
                .handler(context -> {
                    String state = context.get("state");
                    BlockStateWrapper blockState = this.plugin().blockManager().createVanillaBlockState(state);
                    CommandSourceStack source = context.source();
                    if (blockState == null) {
                        source.sendMessage(DebugCommandOutput.error("Could not parse block state '" + state + "'"));
                        return;
                    }
                    String minecraftState = blockState.isCustom() ? BlockStateUtils.getBlockOwnerIdFromState(blockState.minecraftState()).asString() : blockState.getAsString();
                    source.sendMessage(DebugCommandOutput.title("Block State Registry ID"));
                    source.sendMessage(DebugCommandOutput.value("State", minecraftState));
                    source.sendMessage(DebugCommandOutput.value("Registry ID", blockState.registryId()));
                });
    }

    @Override
    public String getFeatureID() {
        return "debug_get_block_state_registry_id";
    }
}
