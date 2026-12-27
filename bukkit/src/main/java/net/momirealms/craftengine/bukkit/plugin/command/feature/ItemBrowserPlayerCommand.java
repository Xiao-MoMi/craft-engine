package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.gui.GuiElementMissingException;

import static net.momirealms.craftengine.core.plugin.locale.MessageConstants.COMMAND_ITEM_BROWSER_MISSING_ELEMENT;

public final class ItemBrowserPlayerCommand extends BukkitCommandFeature {

    public ItemBrowserPlayerCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .playerOnly()
                .handler(context -> {
                    BukkitServerPlayer serverPlayer = this.requirePlayer(context);
                    try {
                        plugin().itemBrowserManager().open(serverPlayer);
                    } catch (GuiElementMissingException e) {
                        this.handleFailure(context, COMMAND_ITEM_BROWSER_MISSING_ELEMENT, Component.text(e.getElement().asString()));
                    }
                });
    }

    @Override
    public String getFeatureID() {
        return "item_browser_player";
    }
}
