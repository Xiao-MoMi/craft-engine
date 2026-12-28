package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.momirealms.craftengine.bukkit.plugin.command.parser.NamespacedKeyParser;
import net.momirealms.craftengine.bukkit.plugin.command.parser.SelectorParser;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.core.item.recipe.Recipe;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.FlagKeys;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.List;

public final class SearchRecipeAdminCommand extends PlayerTargetCommand {

    public SearchRecipeAdminCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .flag(FlagKeys.SILENT_FLAG)
                .required("player", SelectorParser.PLAYERS)
                .required("id", NamespacedKeyParser.INSTANCE, (context, input) -> plugin().itemManager().cachedCustomItemSuggestions())
                .handler(context -> {
                    Collection<Player> players = context.get("player");
                    Key itemId = KeyUtils.namespacedKeyToKey(context.get("id"));
                    List<Recipe> recipes = this.plugin().recipeManager().recipeByResult(itemId);
                    if (recipes.isEmpty()) {
                        this.handleFailure(context, MessageConstants.COMMAND_SEARCH_RECIPE_NOT_FOUND);
                        return;
                    }
                    TranslatableComponent message = players.size() == 1 ? MessageConstants.COMMAND_SEARCH_RECIPE_SUCCESS_SINGLE : MessageConstants.COMMAND_SEARCH_RECIPE_SUCCESS_MULTIPLE;
                    this.openMenus(context, players, player -> this.plugin().itemBrowserManager().openRecipePage(
                            player,
                            null,
                            recipes,
                            0,
                            0,
                            false
                    ), target -> message.arguments(target, Component.text(itemId.asString())));
                });
    }

    @Override
    public String getFeatureID() {
        return "search_recipe_admin";
    }
}
