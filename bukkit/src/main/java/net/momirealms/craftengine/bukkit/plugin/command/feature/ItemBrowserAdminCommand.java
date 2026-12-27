package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.momirealms.craftengine.bukkit.plugin.command.parser.SelectorParser;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import org.bukkit.entity.Player;

import java.util.Collection;

public final class ItemBrowserAdminCommand extends PlayerTargetCommand {

    public ItemBrowserAdminCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .required("players", SelectorParser.PLAYERS)
                .handler(context -> {
                    Collection<Player> players = context.get("players");
                    this.openMenus(context, players, this.plugin().itemBrowserManager()::open);
                });
    }

    @Override
    public String getFeatureID() {
        return "item_browser_admin";
    }
}
