package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.entity.BukkitEntityManager;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.bukkit.plugin.command.parser.LocationParser;
import net.momirealms.craftengine.bukkit.plugin.command.parser.NamespacedKeyParser;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.entity.EntityDefinition;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Location;

public final class SpawnEntityCommand extends BukkitCommandFeature {

    public SpawnEntityCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder.playerOnly()
                .required("id", NamespacedKeyParser.INSTANCE, (context, input) -> plugin().entityManager().spawnSuggestions())
                .optional("location", LocationParser.INSTANCE)
                .handler(context -> {
                    CommandSourceStack source = context.source();
                    Key id = KeyUtils.namespacedKeyToKey(context.get("id"));
                    Location location = context.contains("location") ? context.get("location") : LocationUtils.toLocation(source.position());
                    plugin().scheduler().platform().run(() -> {
                        BukkitEntityManager entities = plugin().entityManager();
                        EntityDefinition definition = entities.getDefinitionOrNull(id);
                        if (definition == null || definition.base() == null) {
                            this.handleFeedback(source, MessageConstants.COMMAND_ENTITY_SPAWN_UNKNOWN, Component.text(id.asString()));
                            return;
                        }
                        boolean spawned = entities.spawn(definition, location);
                        this.handleFeedback(source, spawned ? MessageConstants.COMMAND_ENTITY_SPAWN_SUCCESS : MessageConstants.COMMAND_ENTITY_SPAWN_FAILED, Component.text(id.asString()));
                    }, location);
                });
    }

    @Override
    public String getFeatureID() {
        return "spawn_entity";
    }
}
