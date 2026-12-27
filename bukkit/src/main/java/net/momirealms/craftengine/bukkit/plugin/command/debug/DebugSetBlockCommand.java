package net.momirealms.craftengine.bukkit.plugin.command.debug;

import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.plugin.command.TargetCommand;
import net.momirealms.craftengine.bukkit.plugin.command.parser.LocationParser;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.UpdateFlags;
import net.momirealms.craftengine.core.block.parser.BlockStateParser;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.Suggestion;
import net.momirealms.craftengine.core.plugin.command.parser.StringParser;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import org.bukkit.Location;

public final class DebugSetBlockCommand extends TargetCommand {

    public DebugSetBlockCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .required("location", LocationParser.INSTANCE)
                .required("id", StringParser.GREEDY_FLAG_YIELDING, (context, input) -> BlockStateParser.fillSuggestions(input).stream().map(Suggestion::suggestion).toList())
                .handler(context -> {
                    String data = context.get("id");
                    ImmutableBlockState state = BlockStateParser.deserialize(data);
                    if (state == null) {
                        context.fail(DebugCommandOutput.error("Could not parse block state '" + data + "'"));
                        return;
                    }
                    Location location = context.get("location");
                    this.runAt(context, location, () -> {
                        int x = location.getBlockX();
                        int z = location.getBlockZ();
                        if (!ownsChunks(location.getWorld(), (x - 1) >> 4, (z - 1) >> 4, (x + 1) >> 4, (z + 1) >> 4)) {
                            return Outcome.failure(MessageConstants.COMMAND_REGION_UNAVAILABLE);
                        }
                        if (!CraftEngineBlocks.place(location, state, UpdateFlags.UPDATE_ALL, false)) {
                            return Outcome.failure(DebugCommandOutput.error("Failed to place debug block")
                                    .appendNewline().append(DebugCommandOutput.value("Location", formatLocation(location)))
                                    .appendNewline().append(DebugCommandOutput.value("State", state)));
                        }
                        return Outcome.success(DebugCommandOutput.success("Placed debug block")
                                .appendNewline().append(DebugCommandOutput.value("Location", formatLocation(location)))
                                .appendNewline().append(DebugCommandOutput.value("State", state)));
                    });
                });
    }

    private static String formatLocation(Location location) {
        return location.getWorld().getName() + " @ " + location.getBlockX() + ", " + location.getBlockY() + ", " + location.getBlockZ();
    }

    @Override
    public String getFeatureID() {
        return "debug_set_block";
    }
}
