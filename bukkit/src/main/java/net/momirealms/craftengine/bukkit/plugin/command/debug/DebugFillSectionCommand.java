package net.momirealms.craftengine.bukkit.plugin.command.debug;

import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.UpdateFlags;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.util.MiscUtils;
import net.momirealms.craftengine.core.world.World;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.proxy.minecraft.core.BlockPosProxy;
import net.momirealms.craftengine.proxy.minecraft.core.registries.BuiltInRegistriesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelWriterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BlockProxy;

public final class DebugFillSectionCommand extends BukkitCommandFeature {
    private static final int SECTION_SIZE = 4096;

    public DebugFillSectionCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .playerOnly()
                .handler(context -> {
                    CommandSourceStack source = context.source();
                    WorldPosition position = source.position();
                    World world = position.world();
                    int baseX = MiscUtils.floor(position.x()) & ~15;
                    int baseY = MiscUtils.floor(position.y()) & ~15;
                    int baseZ = MiscUtils.floor(position.z()) & ~15;
                    if (world.worldHeight().isOutsideBuildHeight(baseY) || world.worldHeight().isOutsideBuildHeight(baseY + 15)) {
                        source.sendMessage(DebugCommandOutput.error("The current section is outside the world build height"));
                        return;
                    }

                    Object level = world.minecraftWorld();
                    int index = 0;
                    int changed = 0;
                    for (Object block : (Iterable<?>) BuiltInRegistriesProxy.BLOCK) {
                        if (index == SECTION_SIZE) {
                            break;
                        }
                        Object state = BlockProxy.INSTANCE.getDefaultBlockState(block);
                        // Internal custom block slots are enumerated through loaded definitions below.
                        if (!BlockStateUtils.isVanillaBlock(state)) {
                            continue;
                        }
                        if (place(
                                level,
                                baseX,
                                baseY,
                                baseZ,
                                index++,
                                state
                        )) {
                            changed++;
                        }
                    }
                    int vanillaCount = index;
                    for (BlockDefinition block : plugin().blockManager().loadedBlocks().values()) {
                        if (index == SECTION_SIZE) {
                            break;
                        }
                        Object state = block.defaultState().customBlockState().minecraftState();
                        if (place(
                                level,
                                baseX,
                                baseY,
                                baseZ,
                                index++,
                                state
                        )) {
                            changed++;
                        }
                    }

                    source.sendMessage(DebugCommandOutput.title("Fill Section"));
                    source.sendMessage(DebugCommandOutput.value("Section", world.name() + " @ " + (baseX >> 4) + ", " + (baseY >> 4) + ", " + (baseZ >> 4)));
                    source.sendMessage(DebugCommandOutput.value("Vanilla defaults", vanillaCount));
                    source.sendMessage(DebugCommandOutput.value("Custom defaults", index - vanillaCount));
                    source.sendMessage(DebugCommandOutput.value("Changed blocks", changed));
                    source.sendMessage(DebugCommandOutput.value("Untouched positions", SECTION_SIZE - index));
                });
    }

    private static boolean place(
            Object level,
            int baseX,
            int baseY,
            int baseZ,
            int index,
            Object state
    ) {
        // X advances first, followed by Z and then Y; every position stays in this section.
        Object pos = BlockPosProxy.INSTANCE.newInstance(baseX + (index & 15), baseY + (index >> 8), baseZ + ((index >> 4) & 15));
        return LevelWriterProxy.INSTANCE.setBlock(level, pos, state, UpdateFlags.UPDATE_NO_PHYS | UpdateFlags.UPDATE_SUPPRESS_DROPS);
    }

    @Override
    public String getFeatureID() {
        return "debug_fill_section";
    }
}
