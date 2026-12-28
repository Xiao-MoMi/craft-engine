package net.momirealms.craftengine.bukkit.plugin.command.debug;

import net.momirealms.craftengine.bukkit.plugin.command.TargetCommand;
import net.momirealms.craftengine.bukkit.plugin.command.parser.WorldParser;
import net.momirealms.craftengine.bukkit.util.LevelUtils;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.parser.NumberParser;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.paper.chunk.system.entity.EntityLookupProxy;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.jetbrains.annotations.Nullable;

public final class DebugEntityIdCommand extends TargetCommand {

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
                    Entity entity = findEntity(world, entityId);
                    if (entity == null) {
                        context.fail(DebugCommandOutput.error("Entity was not found")
                                .appendNewline().append(DebugCommandOutput.value("World", world.getName()))
                                .appendNewline().append(DebugCommandOutput.value("Entity ID", entityId)));
                        return;
                    }
                    this.runForEntity(context, entity, target -> Outcome.success(DebugCommandOutput.title("Entity Lookup")
                            .appendNewline().append(DebugCommandOutput.value("World", target.getWorld().getName()))
                            .appendNewline().append(DebugCommandOutput.value("Entity ID", entityId))
                            .appendNewline().append(DebugCommandOutput.value("Entity", CraftEntityProxy.INSTANCE.getEntity(target).toString()))));
                });
    }

    @Nullable
    private static Entity findEntity(World world, int entityId) {
        if (VersionHelper.hasPaperPatch) {
            Object handle = EntityLookupProxy.INSTANCE.get(LevelUtils.getEntityLookup(world), entityId);
            return handle == null ? null : EntityProxy.INSTANCE.getBukkitEntity(handle);
        }
        for (Entity entity : world.getEntities()) {
            if (entity.getEntityId() == entityId) {
                return entity;
            }
        }
        return null;
    }

    @Override
    public String getFeatureID() {
        return "debug_entity_id";
    }
}
