package net.momirealms.craftengine.bukkit.plugin.command.debug;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurnitureManager;
import net.momirealms.craftengine.bukkit.entity.furniture.behavior.DisplayItemFurnitureBehaviorTemplate;
import net.momirealms.craftengine.bukkit.entity.furniture.behavior.SimpleStorageFurnitureBehaviorTemplate;
import net.momirealms.craftengine.bukkit.plugin.command.TargetCommand;
import net.momirealms.craftengine.bukkit.plugin.command.parser.LocationParser;
import net.momirealms.craftengine.bukkit.plugin.command.parser.NamespacedKeyParser;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.entity.furniture.FurnitureDefinition;
import net.momirealms.craftengine.core.entity.furniture.FurnitureVariant;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviorTemplate;
import net.momirealms.craftengine.core.entity.furniture.hitbox.FurnitureHitBoxConfig;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.FlagKeys;
import net.momirealms.craftengine.core.plugin.command.Suggestion;
import net.momirealms.craftengine.core.plugin.command.parser.StringParser;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.MiscUtils;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.core.world.collision.AABB;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;

import java.util.ArrayList;
import java.util.List;

public final class DebugSpawnFurnitureCommand extends TargetCommand {

    public DebugSpawnFurnitureCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .required("location", LocationParser.INSTANCE)
                .required("id", NamespacedKeyParser.INSTANCE, (context, input) -> plugin().furnitureManager().cachedSuggestions())
                .optional("variant", StringParser.QUOTED, (context, input) -> {
                    NamespacedKey namespacedKey = context.get("id");
                    Key id = KeyUtils.namespacedKeyToKey(namespacedKey);
                    BukkitFurnitureManager furnitureManager = BukkitFurnitureManager.instance();
                    FurnitureDefinition config = furnitureManager.furnitureById(id).orElse(null);
                    return config == null ? List.of() : config.variants().keySet().stream().map(Suggestion::suggestion).toList();
                })
                .flag(FlagKeys.SILENT_FLAG)
                .handler(context -> {
                    NamespacedKey namespacedKey = context.get("id");
                    Key id = KeyUtils.namespacedKeyToKey(namespacedKey);
                    BukkitFurnitureManager furnitureManager = BukkitFurnitureManager.instance();
                    FurnitureDefinition furnitureDefinition = furnitureManager.furnitureById(id).orElse(null);
                    if (furnitureDefinition == null) {
                        context.fail(DebugCommandOutput.error("Unknown furniture '" + id + "'"));
                        return;
                    }
                    Location location = context.get("location");
                    String name = context.contains("variant") ? context.get("variant") : furnitureDefinition.anyVariantName();
                    FurnitureVariant variant = furnitureDefinition.getVariant(name);
                    if (variant == null) {
                        this.handleFailure(context, MessageConstants.COMMAND_FURNITURE_UNKNOWN_VARIANT, Component.text(id.asString()), Component.text(name));
                        return;
                    }
                    boolean silent = context.flags().hasFlag(FlagKeys.SILENT);
                    this.runAt(context, location, () -> {
                        if (VersionHelper.hasFoliaPatch && !ownsHitboxes(location, furnitureDefinition, variant)) {
                            return Outcome.failure(MessageConstants.COMMAND_REGION_UNAVAILABLE);
                        }
                        BukkitFurniture placed = CraftEngineFurniture.place(location, furnitureDefinition, name, !silent);
                        if (placed == null || !placed.isValid()) {
                            return Outcome.failure(MessageConstants.COMMAND_FURNITURE_PLACE_FAILED.arguments(Component.text(id.asString())));
                        }
                        if (silent) {
                            return Outcome.SUCCESS;
                        }
                        return Outcome.success(DebugCommandOutput.success("Spawned debug furniture")
                                .appendNewline().append(DebugCommandOutput.value("Furniture", id))
                                .appendNewline().append(DebugCommandOutput.value("Variant", placed.currentVariant().name()))
                                .appendNewline().append(DebugCommandOutput.value("Location", formatLocation(location))));
                    });
                });
    }

    private static boolean ownsHitboxes(Location location, FurnitureDefinition definition, FurnitureVariant variant) {
        WorldPosition position = LocationUtils.toWorldPosition(location);
        List<AABB> bounds = new ArrayList<>(variant.hitBoxConfigs().size());
        List<FurnitureHitBoxConfig<?>> hitboxes = new ArrayList<>(variant.hitBoxConfigs());
        for (FurnitureBehaviorTemplate behavior : definition.behaviors()) {
            if (behavior instanceof SimpleStorageFurnitureBehaviorTemplate storage) {
                SimpleStorageFurnitureBehaviorTemplate.VariantRule rule = storage.variantRules.get(variant.name());
                if (rule != null) {
                    hitboxes.addAll(rule.hitBoxConfigs());
                }
            } else if (behavior instanceof DisplayItemFurnitureBehaviorTemplate display) {
                DisplayItemFurnitureBehaviorTemplate.VariantRule rule = display.variantRules.get(variant.name());
                if (rule != null) {
                    hitboxes.addAll(rule.hitBoxConfigs());
                }
            }
        }
        for (FurnitureHitBoxConfig<?> hitbox : hitboxes) {
            hitbox.prepareBoundingBox(position, bounds::add, true);
        }
        for (AABB box : bounds) {
            if (!ownsChunks(location.getWorld(), MiscUtils.floor(box.minX) >> 4, MiscUtils.floor(box.minZ) >> 4, MiscUtils.floor(box.maxX) >> 4, MiscUtils.floor(box.maxZ) >> 4)) {
                return false;
            }
        }
        return true;
    }

    private static String formatLocation(Location location) {
        return location.getWorld().getName() + " @ " + location.getBlockX() + ", " + location.getBlockY() + ", " + location.getBlockZ();
    }

    @Override
    public String getFeatureID() {
        return "debug_spawn_furniture";
    }
}
