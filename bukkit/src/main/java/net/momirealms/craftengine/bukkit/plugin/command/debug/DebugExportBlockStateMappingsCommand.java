package net.momirealms.craftengine.bukkit.plugin.command.debug;

import com.google.gson.stream.JsonWriter;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.core.block.BlockManager;
import net.momirealms.craftengine.core.block.BlockRegistryMirror;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.network.NetworkManager;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class DebugExportBlockStateMappingsCommand extends BukkitCommandFeature {

    public DebugExportBlockStateMappingsCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .handler(context -> {
                    CommandSourceStack source = context.source();
                    int vanillaStates = plugin().blockManager().vanillaBlockStateCount();
                    int totalStates = BlockRegistryMirror.size();
                    int exportedVanillaStates = 0;
                    int exportedCustomStates = 0;
                    NetworkManager networkManager = plugin().networkManager();
                    Path output = plugin().dataFolderPath().resolve("debug").resolve("block-state-mappings.json");
                    try {
                        Files.createDirectories(output.getParent());
                        try (JsonWriter writer = new JsonWriter(Files.newBufferedWriter(output))) {
                            writer.setIndent("  ");
                            writer.beginObject();
                            for (int stateId = 0; stateId < totalStates; stateId++) {
                                // 只导出实际发给原版客户端的非恒等映射。
                                int targetId = networkManager.remapBlockState(stateId, false);
                                if (targetId == stateId) {
                                    continue;
                                }
                                String sourceState = stateId < vanillaStates
                                        ? BlockRegistryMirror.byId(stateId).getAsString()
                                        : BlockManager.createCustomBlockKey(stateId - vanillaStates).asString();
                                writer.name(sourceState).value(BlockRegistryMirror.byId(targetId).getAsString());
                                if (stateId < vanillaStates) {
                                    exportedVanillaStates++;
                                } else {
                                    exportedCustomStates++;
                                }
                            }
                            writer.endObject();
                        }
                    } catch (IOException e) {
                        plugin().logger().warn("Failed to export block state mappings", e);
                        context.fail(DebugCommandOutput.error("Failed to export block state mappings")
                                .appendNewline().append(DebugCommandOutput.value("Output", output)));
                        return;
                    }
                    source.sendMessage(DebugCommandOutput.success("Exported block state mappings"));
                    source.sendMessage(DebugCommandOutput.value("Vanilla States", exportedVanillaStates));
                    source.sendMessage(DebugCommandOutput.value("Custom States", exportedCustomStates));
                    source.sendMessage(DebugCommandOutput.value("Output", output));
                });
    }

    @Override
    public String getFeatureID() {
        return "debug_export_block_state_mappings";
    }
}
