package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.plugin.command.TargetCommand;
import net.momirealms.craftengine.bukkit.plugin.command.parser.NamespacedKeyParser;
import net.momirealms.craftengine.bukkit.plugin.command.parser.SelectorParser;
import net.momirealms.craftengine.bukkit.util.EnchantmentUtils;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CommandFlag;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.FlagKeys;
import net.momirealms.craftengine.core.plugin.command.Suggestion;
import net.momirealms.craftengine.core.plugin.command.parser.EnumParser;
import net.momirealms.craftengine.core.plugin.command.parser.NumberParser;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.Collection;
import java.util.concurrent.CompletableFuture;

public final class EnchantCommand extends TargetCommand {

    public EnchantCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @SuppressWarnings("deprecation")
    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .required("entity", SelectorParser.ENTITIES)
                .required("enchantment", NamespacedKeyParser.INSTANCE, (context, input) -> Registry.ENCHANTMENT.stream()
                        .map(enchantment -> Suggestion.suggestion(enchantment.getKey().toString()))
                        .toList())
                .optional("level", NumberParser.integerParser(1))
                .flag(FlagKeys.SILENT_FLAG)
                .flag(CommandFlag.of("ignore-level"))
                .flag(CommandFlag.of("ignore-conflict"))
                .flag(CommandFlag.of("ignore-incompatible"))
                .flag(CommandFlag.of("slot", EnumParser.enumParser(EquipmentSlot.class)))
                .handler(context -> {
                    NamespacedKey enchantmentKey = context.get("enchantment");
                    Enchantment enchantment = Registry.ENCHANTMENT.get(enchantmentKey);
                    if (enchantment == null) {
                        this.handleFailure(context, MessageConstants.COMMAND_ENCHANT_FAILURE_NOT_EXIST, Component.text(KeyUtils.namespacedKeyToKey(enchantmentKey).asString()));
                        return;
                    }

                    int level = context.getOrDefault("level", 1);
                    EquipmentSlot slot = context.flags().getValue("slot", EquipmentSlot.HAND);

                    if (!context.flags().hasFlag("ignore-level") && enchantment.getMaxLevel() < level) {
                        this.handleFailure(context, MessageConstants.COMMAND_ENCHANT_FAILURE_LEVEL, Component.text(level), Component.text(enchantment.getMaxLevel()));
                        return;
                    }

                    boolean ignoreIncompatible = context.flags().hasFlag("ignore-incompatible");
                    boolean ignoreConflict = context.flags().hasFlag("ignore-conflict");
                    Collection<Entity> targets = context.get("entity");

                    boolean single = targets.size() == 1;
                    Component enchantmentName = EnchantmentUtils.getFullName(enchantment, level);
                    Outcome noTarget = Outcome.failure(MessageConstants.COMMAND_ENCHANT_FAILURE_NO_TARGET);
                    this.applyToEntities(context, targets, entity -> {
                        EntityEquipment equipment = entity instanceof LivingEntity livingEntity ? livingEntity.getEquipment() : null;
                        if (equipment == null) {
                            return CompletableFuture.completedFuture(single ? Outcome.failure(MessageConstants.COMMAND_ENCHANT_FAILURE_ENTITY.arguments(Component.text(entity.getName()))) : noTarget);
                        }
                        ItemStack itemStack = equipment.getItem(slot);
                        if (ItemStackUtils.isEmpty(itemStack)) {
                            return CompletableFuture.completedFuture(single ? Outcome.failure(MessageConstants.COMMAND_ENCHANT_FAILURE_ITEMLESS.arguments(Component.text(entity.getName()))) : noTarget);
                        }
                        if ((!ignoreIncompatible && !enchantment.canEnchantItem(itemStack)) || (!ignoreConflict && this.hasConflicts(enchantment, itemStack))) {
                            return CompletableFuture.completedFuture(single ? Outcome.failure(MessageConstants.COMMAND_ENCHANT_FAILURE_INCOMPATIBLE.arguments(Component.translatable(ItemStackUtils.getDescriptionId(itemStack)))) : noTarget);
                        }
                        itemStack.addUnsafeEnchantment(enchantment, level);
                        equipment.setItem(slot, itemStack);
                        return CompletableFuture.completedFuture(single ? Outcome.success(MessageConstants.COMMAND_ENCHANT_SUCCESS_SINGLE.arguments(enchantmentName, Component.text(entity.getName()))) : Outcome.SUCCESS);
                    }, (size, count) -> Outcome.success(MessageConstants.COMMAND_ENCHANT_SUCCESS_MULTIPLE.arguments(enchantmentName, Component.text(size))));
                });
    }

    private boolean hasConflicts(Enchantment enchantment, ItemStack itemStack) {
        for (Enchantment applied : itemStack.getEnchantments().keySet()) {
            if (applied.conflictsWith(enchantment)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public String getFeatureID() {
        return "enchant";
    }
}
