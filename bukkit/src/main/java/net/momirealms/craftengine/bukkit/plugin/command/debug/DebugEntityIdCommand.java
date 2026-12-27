package net.momirealms.craftengine.bukkit.plugin.command.debug;

import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.bukkit.plugin.command.parser.WorldParser;
import net.momirealms.craftengine.bukkit.util.LevelUtils;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.parser.NumberParser;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.CraftWorldProxy;
import net.momirealms.craftengine.proxy.paper.chunk.system.entity.EntityLookupProxy;
import org.bukkit.World;

public final class DebugEntityIdCommand extends BukkitCommandFeature {

    public DebugEntityIdCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .required("world", WorldParser.INSTANCE)
                .required("entityId", NumberParser.integerParser())
                .handler(context -> {
                    World world = context.get("world");
                    int entityId = context.get("entityId");
                    Object level = CraftWorldProxy.INSTANCE.getWorld(world);
                    Object entityLookup = LevelUtils.getEntityLookup(level);
                    Object entity = EntityLookupProxy.INSTANCE.get(entityLookup, entityId);
                    CommandSourceStack source = context.source();
                    if (entity == null) {
                        context.fail(DebugCommandOutput.error("Entity was not found")
                                .appendNewline().append(DebugCommandOutput.value("World", world.getName()))
                                .appendNewline().append(DebugCommandOutput.value("Entity ID", entityId)));
                        return;
                    }
                    source.sendMessage(DebugCommandOutput.title("Entity Lookup"));
                    source.sendMessage(DebugCommandOutput.value("World", world.getName()));
                    source.sendMessage(DebugCommandOutput.value("Entity ID", entityId));
                    source.sendMessage(DebugCommandOutput.value("Entity", entity.toString()));
                });
    }

    @Override
    public String getFeatureID() {
        return "debug_entity_id";
    }
}
