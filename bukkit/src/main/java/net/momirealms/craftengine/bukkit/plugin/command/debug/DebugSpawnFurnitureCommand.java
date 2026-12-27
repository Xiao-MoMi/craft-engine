package net.momirealms.craftengine.bukkit.plugin.command.debug;

import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurnitureManager;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.bukkit.plugin.command.parser.LocationParser;
import net.momirealms.craftengine.bukkit.plugin.command.parser.NamespacedKeyParser;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.core.entity.furniture.FurnitureDefinition;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.FlagKeys;
import net.momirealms.craftengine.core.plugin.command.Suggestion;
import net.momirealms.craftengine.core.plugin.command.parser.StringParser;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.command.CommandSender;

import java.util.List;
import java.util.Optional;

public final class DebugSpawnFurnitureCommand extends BukkitCommandFeature<CommandSender> {

    public DebugSpawnFurnitureCommand(CraftEngineCommandManager<CommandSender> commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder<? extends CommandSender> assembleCommand(Command.Builder<CommandSender> builder) {
        return builder
                .required("location", LocationParser.INSTANCE)
                .required("id", NamespacedKeyParser.INSTANCE, (context, input) -> plugin().furnitureManager().cachedSuggestions())
                .optional("variant", StringParser.SINGLE, (context, input) -> {
                    NamespacedKey namespacedKey = context.get("id");
                    Key id = KeyUtils.namespacedKeyToKey(namespacedKey);
                    BukkitFurnitureManager furnitureManager = BukkitFurnitureManager.instance();
                    Optional<FurnitureDefinition> optionalCustomFurniture = furnitureManager.furnitureById(id);
                    return optionalCustomFurniture.map(config -> config.variants().keySet().stream().map(Suggestion::suggestion).toList()).orElse(List.of());
                })
                .flag(FlagKeys.SILENT_FLAG)
                .handler(context -> {
                    NamespacedKey namespacedKey = context.get("id");
                    Key id = KeyUtils.namespacedKeyToKey(namespacedKey);
                    BukkitFurnitureManager furnitureManager = BukkitFurnitureManager.instance();
                    Optional<FurnitureDefinition> optionalCustomFurniture = furnitureManager.furnitureById(id);
                    if (optionalCustomFurniture.isEmpty()) {
                        if (!context.flags().hasFlag("silent")) {
                            plugin().senderFactory().wrap(context.sender()).sendMessage(
                                    DebugCommandOutput.error("Unknown furniture '" + id + "'"));
                        }
                        return;
                    }
                    Location location = context.get("location");
                    FurnitureDefinition furnitureDefinition = optionalCustomFurniture.get();
                    String variant = context.contains("variant") ? context.get("variant") : furnitureDefinition.anyVariantName();
                    boolean playSound = context.flags().hasFlag("silent");
                    CraftEngineFurniture.place(location, furnitureDefinition, variant, playSound);
                    if (!context.flags().hasFlag("silent")) {
                        var sender = plugin().senderFactory().wrap(context.sender());
                        sender.sendMessage(DebugCommandOutput.success("Spawned debug furniture"));
                        sender.sendMessage(DebugCommandOutput.value("Furniture", id));
                        sender.sendMessage(DebugCommandOutput.value("Variant", variant));
                        sender.sendMessage(DebugCommandOutput.value("Location", formatLocation(location)));
                    }
                });
    }

    private static String formatLocation(Location location) {
        return location.getWorld().getName() + " @ " + location.getBlockX() + ", " + location.getBlockY() + ", " + location.getBlockZ();
    }

    @Override
    public String getFeatureID() {
        return "debug_spawn_furniture";
    }
}
