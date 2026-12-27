package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.bukkit.item.BukkitItemManager;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.bukkit.plugin.command.parser.NamespacedKeyParser;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.bukkit.util.PlayerUtils;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.ItemDefinition;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.FlagKeys;
import net.momirealms.craftengine.core.plugin.command.parser.NumberParser;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.NamespacedKey;

public final class GetItemCommand extends BukkitCommandFeature {

    public GetItemCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .playerOnly()
                .flag(FlagKeys.SILENT_FLAG)
                .required("id", NamespacedKeyParser.INSTANCE, (context, input) -> plugin().itemManager().cachedCustomItemSuggestions())
                .optional("amount", NumberParser.integerParser(1, 9999))
                .handler(context -> {
                    BukkitServerPlayer serverPlayer = this.requirePlayer(context);
                    int amount = context.getOrDefault("amount", 1);
                    NamespacedKey namespacedKey = context.get("id");
                    Key itemId = KeyUtils.namespacedKeyToKey(namespacedKey);
                    ItemDefinition itemDefinition = CraftEngineItems.byId(itemId);
                    if (itemDefinition == null) {
                        itemDefinition = BukkitItemManager.instance().getItemDefinitionByPath(itemId.value()).orElse(null);
                        if (itemDefinition == null) {
                            handleFeedback(context, MessageConstants.COMMAND_ITEM_GET_FAILURE_NOT_EXIST, Component.text(itemId.toString()));
                            return;
                        } else {
                            itemId = itemDefinition.id();
                        }
                    }
                    Item builtItem = itemDefinition.buildItem(serverPlayer);
                    if (builtItem != null) {
                        PlayerUtils.giveItem(serverPlayer, amount, builtItem, true);
                    }
                    handleFeedback(context, MessageConstants.COMMAND_ITEM_GET_SUCCESS, Component.text(amount), Component.text(itemId.toString()));
                });
    }



    @Override
    public String getFeatureID() {
        return "get_item";
    }
}
