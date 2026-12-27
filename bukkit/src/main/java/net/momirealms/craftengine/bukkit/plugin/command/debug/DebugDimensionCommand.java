package net.momirealms.craftengine.bukkit.plugin.command.debug;

import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.World;
import net.momirealms.craftengine.proxy.minecraft.core.HolderProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;

public final class DebugDimensionCommand extends BukkitCommandFeature {

    public DebugDimensionCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .playerOnly()
                .handler(context -> {
                    CommandSourceStack source = context.source();
                    World world = source.position().world();
                    Key dimension = world.dimension();
                    Object dimensionTypeHolder = LevelProxy.INSTANCE.getDimensionTypeRegistration(world.minecraftWorld());
                    String dimensionType = HolderProxy.ReferenceProxy.CLASS.isInstance(dimensionTypeHolder)
                            ? KeyUtils.unwrapHolder(dimensionTypeHolder).asString()
                            : "<unregistered>";

                    source.sendMessage(DebugCommandOutput.title("Dimension"));
                    source.sendMessage(DebugCommandOutput.value("Bukkit world", world.name()));
                    source.sendMessage(DebugCommandOutput.value("Dimension", dimension.asString()));
                    source.sendMessage(DebugCommandOutput.value("Dimension type", dimensionType));
                });
    }

    @Override
    public String getFeatureID() {
        return "debug_dimension";
    }
}
