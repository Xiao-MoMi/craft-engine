package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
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

public final class EnchantCommand extends BukkitCommandFeature {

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

                    int successCount = 0;
                    for (Entity entity : targets) {
                        if (!(entity instanceof LivingEntity livingEntity)) {
                            if (targets.size() != 1) {
                                continue;
                            }
                            this.handleFailure(context, MessageConstants.COMMAND_ENCHANT_FAILURE_ENTITY, Component.text(entity.getName()));
                            return;
                        }

                        EntityEquipment equipment = livingEntity.getEquipment();
                        if (equipment == null) {
                            if (targets.size() != 1) {
                                continue;
                            }
                            this.handleFailure(context, MessageConstants.COMMAND_ENCHANT_FAILURE_ENTITY, Component.text(entity.getName()));
                            return;
                        }

                        ItemStack itemStack = equipment.getItem(slot);
                        if (ItemStackUtils.isEmpty(itemStack)) {
                            if (targets.size() != 1) {
                                continue;
                            }
                            this.handleFailure(context, MessageConstants.COMMAND_ENCHANT_FAILURE_ITEMLESS, Component.text(livingEntity.getName()));
                            return;
                        }

                        if ((!enchantment.canEnchantItem(itemStack) && !ignoreIncompatible)
                                || (hasConflicts(enchantment, itemStack) && !ignoreConflict)) {
                            if (targets.size() != 1) {
                                continue;
                            }
                            this.handleFailure(context, MessageConstants.COMMAND_ENCHANT_FAILURE_INCOMPATIBLE, Component.translatable(ItemStackUtils.getDescriptionId(itemStack)));
                            return;
                        }

                        itemStack.addUnsafeEnchantment(enchantment, level);
                        equipment.setItem(slot, itemStack);
                        successCount++;
                    }

                    if (successCount == 0) {
                        this.handleFailure(context, MessageConstants.COMMAND_ENCHANT_FAILURE_NO_TARGET);
                        return;
                    }

                    Component enchantmentName = EnchantmentUtils.getFullName(enchantment, level);
                    if (targets.size() == 1) {
                        this.handleFeedback(context, MessageConstants.COMMAND_ENCHANT_SUCCESS_SINGLE, enchantmentName, Component.text(targets.iterator().next().getName()));
                    } else {
                        this.handleFeedback(context, MessageConstants.COMMAND_ENCHANT_SUCCESS_MULTIPLE, enchantmentName, Component.text(successCount));
                    }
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
