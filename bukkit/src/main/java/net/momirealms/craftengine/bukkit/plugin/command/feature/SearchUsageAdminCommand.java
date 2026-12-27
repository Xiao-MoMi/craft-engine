package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.bukkit.plugin.command.parser.NamespacedKeyParser;
import net.momirealms.craftengine.bukkit.plugin.command.parser.SelectorParser;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.core.item.recipe.Recipe;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.List;

public final class SearchUsageAdminCommand extends BukkitCommandFeature {

    public SearchUsageAdminCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .required("player", SelectorParser.PLAYERS)
                .required("id", NamespacedKeyParser.INSTANCE, (context, input) -> plugin().itemManager().cachedCustomItemSuggestions())
                .handler(context -> {
                    Collection<Player> players = context.get("player");
                    Key itemId = KeyUtils.namespacedKeyToKey(context.get("id"));
                    List<Recipe> recipes = this.plugin().recipeManager().recipeByIngredient(itemId);
                    if (recipes.isEmpty()) {
                        this.handleFailure(context, MessageConstants.COMMAND_SEARCH_USAGE_NOT_FOUND);
                        return;
                    }
                    for (Player player : players) {
                        BukkitServerPlayer serverPlayer = BukkitAdaptor.adapt(player);
                        if (serverPlayer != null) {
                            this.plugin().itemBrowserManager().openRecipePage(
                                    serverPlayer,
                                    null,
                                    recipes,
                                    0,
                                    0,
                                    false
                            );
                        }
                    }
                });
    }

    @Override
    public String getFeatureID() {
        return "search_usage_admin";
    }
}
