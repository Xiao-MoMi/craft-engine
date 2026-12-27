package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.entity.BukkitEntityManager;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.bukkit.plugin.command.parser.LocationParser;
import net.momirealms.craftengine.bukkit.plugin.command.parser.NamespacedKeyParser;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.core.entity.EntityDefinition;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class SpawnEntityCommand extends BukkitCommandFeature<CommandSender> {

    public SpawnEntityCommand(CraftEngineCommandManager<CommandSender> commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder<? extends CommandSender> assembleCommand(Command.Builder<CommandSender> builder) {
        return builder.senderType(Player.class)
                .required("id", NamespacedKeyParser.INSTANCE, (context, input) -> plugin().entityManager().spawnSuggestions())
                .optional("location", LocationParser.INSTANCE)
                .handler(context -> {
                    Player sender = context.sender();
                    Key id = KeyUtils.namespacedKeyToKey(context.get("id"));
                    Location location = context.contains("location") ? context.get("location") : sender.getLocation();
                    plugin().scheduler().platform().run(() -> {
                        BukkitEntityManager entities = plugin().entityManager();
                        EntityDefinition definition = entities.getDefinitionOrNull(id);
                        if (definition == null || definition.base() == null) {
                            handleFeedback(sender, MessageConstants.COMMAND_ENTITY_SPAWN_UNKNOWN, Component.text(id.asString()));
                            return;
                        }
                        boolean spawned = entities.spawn(definition, location);
                        handleFeedback(sender, spawned ? MessageConstants.COMMAND_ENTITY_SPAWN_SUCCESS : MessageConstants.COMMAND_ENTITY_SPAWN_FAILED,
                                Component.text(id.asString()));
                    }, location);
                });
    }

    @Override
    public String getFeatureID() {
        return "spawn_entity";
    }
}
