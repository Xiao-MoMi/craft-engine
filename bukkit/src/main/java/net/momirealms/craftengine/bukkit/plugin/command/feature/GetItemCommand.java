package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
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
                    String id = context.rawInput("id");
                    ItemDefinition definition = this.plugin().itemManager().resolveCommandItem(KeyUtils.namespacedKeyToKey(context.get("id")), id.indexOf(':') < 0);
                    if (definition == null) {
                        this.handleFailure(context, MessageConstants.COMMAND_ITEM_GET_FAILURE_NOT_EXIST, Component.text(id));
                        return;
                    }
                    Item item = definition.buildItem(serverPlayer);
                    if (item == null || item.isEmpty()) {
                        this.handleFailure(context, MessageConstants.COMMAND_ITEM_GET_FAILURE_BUILD, Component.text(definition.id().asString()));
                        return;
                    }
                    PlayerUtils.giveItem(serverPlayer, amount, item, true);
                    this.handleFeedback(context, MessageConstants.COMMAND_ITEM_GET_SUCCESS, Component.text(amount), Component.text(definition.id().asString()));
                });
    }

    @Override
    public String getFeatureID() {
        return "get_item";
    }
}
