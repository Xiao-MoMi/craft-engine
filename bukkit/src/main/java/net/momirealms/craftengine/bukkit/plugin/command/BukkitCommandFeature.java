package net.momirealms.craftengine.bukkit.plugin.command;

import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.AbstractCommandFeature;
import net.momirealms.craftengine.core.plugin.command.CommandContext;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;

public abstract class BukkitCommandFeature extends AbstractCommandFeature {

    public BukkitCommandFeature(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    protected final BukkitServerPlayer requirePlayer(CommandContext context) {
        return (BukkitServerPlayer) context.source().requirePlayer();
    }

    @Override
    public BukkitCraftEngine plugin() {
        return (BukkitCraftEngine) super.plugin();
    }
}
