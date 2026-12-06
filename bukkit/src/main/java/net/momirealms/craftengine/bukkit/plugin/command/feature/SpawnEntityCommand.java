package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.entity.BukkitEntityManager;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.core.entity.EntityDefinition;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.incendo.cloud.Command;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.bukkit.parser.NamespacedKeyParser;
import org.incendo.cloud.bukkit.parser.location.LocationParser;

import java.util.concurrent.CompletableFuture;

public final class SpawnEntityCommand extends BukkitCommandFeature<CommandSender> {

    public SpawnEntityCommand(CraftEngineCommandManager<CommandSender> commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder<? extends CommandSender> assembleCommand(CommandManager<CommandSender> manager, Command.Builder<CommandSender> builder) {
        return builder.senderType(Player.class)
                .required("id", NamespacedKeyParser.namespacedKeyComponent().suggestionProvider((context, input) ->
                        CompletableFuture.completedFuture(plugin().entityManager().spawnSuggestions())))
                .optional("location", LocationParser.locationParser())
                .handler(context -> {
                    Player sender = context.sender();
                    Key id = KeyUtils.namespacedKeyToKey(context.get("id"));
                    Location location = context.contains("location") ? context.get("location") : sender.getLocation();
                    plugin().scheduler().platform().run(() -> {
                        BukkitEntityManager entities = plugin().entityManager();
                        EntityDefinition definition = entities.entityDefinition(id);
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
