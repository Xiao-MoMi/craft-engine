package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.plugin.command.parser.NamespacedKeyParser;
import net.momirealms.craftengine.bukkit.plugin.command.parser.SelectorParser;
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
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.concurrent.CompletableFuture;

public final class GiveItemCommand extends PlayerTargetCommand {

    public GiveItemCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .flag(FlagKeys.SILENT_FLAG)
                .required("player", SelectorParser.PLAYERS)
                .required("id", NamespacedKeyParser.INSTANCE, (context, input) -> plugin().itemManager().cachedCustomItemSuggestions())
                .optional("amount", NumberParser.integerParser(1, 9999))
                .handler(context -> {
                    Collection<Player> players = context.get("player");
                    int amount = context.getOrDefault("amount", 1);
                    String id = context.rawInput("id");
                    ItemDefinition definition = this.plugin().itemManager().resolveCommandItem(KeyUtils.namespacedKeyToKey(context.get("id")), id.indexOf(':') < 0);
                    if (definition == null) {
                        this.handleFailure(context, MessageConstants.COMMAND_ITEM_GIVE_FAILURE_NOT_EXIST, Component.text(id));
                        return;
                    }
                    this.applyToPlayers(context, players, player -> {
                        Item item = definition.buildItem(player);
                        if (item == null || item.isEmpty()) {
                            return CompletableFuture.completedFuture(Outcome.FAILED);
                        }
                        PlayerUtils.giveItem(player, amount, item, true);
                        return CompletableFuture.completedFuture(Outcome.SUCCESS);
                    }, target -> this.handleFeedback(context, players.size() == 1 ? MessageConstants.COMMAND_ITEM_GIVE_SUCCESS_SINGLE : MessageConstants.COMMAND_ITEM_GIVE_SUCCESS_MULTIPLE, Component.text(amount), Component.text(definition.id().asString()), target));
                });
    }

    @Override
    public String getFeatureID() {
        return "give_item";
    }
}
