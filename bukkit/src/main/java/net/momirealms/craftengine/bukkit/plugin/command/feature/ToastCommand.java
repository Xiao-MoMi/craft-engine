package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.plugin.command.parser.NamespacedKeyParser;
import net.momirealms.craftengine.bukkit.plugin.command.parser.SelectorParser;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.core.advancement.AdvancementType;
import net.momirealms.craftengine.core.item.BuildableItem;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.FlagKeys;
import net.momirealms.craftengine.core.plugin.command.parser.EnumParser;
import net.momirealms.craftengine.core.plugin.command.parser.StringParser;
import net.momirealms.craftengine.core.plugin.context.PlayerOptionalContext;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import net.momirealms.craftengine.core.util.AdventureHelper;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.concurrent.CompletableFuture;

public final class ToastCommand extends PlayerTargetCommand {

    public ToastCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .flag(FlagKeys.SILENT_FLAG)
                .required("players", SelectorParser.PLAYERS)
                .required("type", EnumParser.enumParser(AdvancementType.class))
                .required("item", NamespacedKeyParser.INSTANCE, (context, input) -> this.plugin().itemManager().cachedItemSuggestions())
                .required("message", StringParser.GREEDY_FLAG_YIELDING)
                .handler(context -> {
                    Collection<Player> players = context.get("players");
                    AdvancementType type = context.get("type");
                    NamespacedKey namespacedKey = context.get("item");
                    Key key = KeyUtils.namespacedKeyToKey(namespacedKey);
                    String message = context.get("message");
                    BuildableItem buildableItem = this.plugin().itemManager().getBuildableItem(key).orElse(null);
                    if (buildableItem == null) {
                        this.handleFailure(context, MessageConstants.COMMAND_TOAST_FAILURE_ITEM_NOT_EXIST, Component.text(key.asString()));
                        return;
                    }
                    String formatted = AdventureHelper.legacyToMiniMessage(message);
                    this.applyToPlayers(context, players, player -> {
                        Item icon = buildableItem.buildItem(player);
                        if (icon == null || icon.isEmpty()) {
                            return CompletableFuture.completedFuture(Outcome.FAILED);
                        }
                        Component text = AdventureHelper.deserialize(formatted, PlayerOptionalContext.of(player));
                        player.sendToast(text, icon, type);
                        return CompletableFuture.completedFuture(Outcome.SUCCESS);
                    }, target -> this.handleFeedback(context, players.size() == 1 ? MessageConstants.COMMAND_TOAST_SUCCESS_SINGLE : MessageConstants.COMMAND_TOAST_SUCCESS_MULTIPLE, Component.text(key.asString()), target));
                });
    }

    @Override
    public String getFeatureID() {
        return "toast";
    }
}
