package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.recipe.Recipe;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import net.momirealms.craftengine.core.util.ItemUtils;
import net.momirealms.craftengine.core.util.Key;

import java.util.List;

public final class SearchRecipePlayerCommand extends BukkitCommandFeature {

    public SearchRecipePlayerCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .playerOnly()
                .handler(context -> {
                    BukkitServerPlayer serverPlayer = this.requirePlayer(context);
                    Item item = serverPlayer.getItemInHand(InteractionHand.MAIN_HAND);
                    if (ItemUtils.isEmpty(item)) {
                        this.handleFailure(context, MessageConstants.COMMAND_SEARCH_RECIPE_NO_ITEM);
                        return;
                    }
                    Key itemId = item.id();
                    List<Recipe> inRecipes = plugin().recipeManager().recipeByResult(itemId);
                    if (!inRecipes.isEmpty()) {
                        plugin().itemBrowserManager().openRecipePage(serverPlayer, null, inRecipes, 0, 0, false);
                    } else {
                        this.handleFailure(context, MessageConstants.COMMAND_SEARCH_RECIPE_NOT_FOUND);
                    }
                });
    }

    @Override
    public String getFeatureID() {
        return "search_recipe_player";
    }
}
