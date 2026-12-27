package net.momirealms.craftengine.bukkit.plugin.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.AbstractCommandFeature;
import net.momirealms.craftengine.core.plugin.command.CommandContext;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.util.Pair;
import org.bukkit.entity.Entity;

import java.util.Collection;

public abstract class BukkitCommandFeature extends AbstractCommandFeature {

    public BukkitCommandFeature(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    protected final BukkitServerPlayer requirePlayer(CommandContext context) {
        return (BukkitServerPlayer) context.source().requirePlayer();
    }

    public Pair<TranslatableComponent.Builder, Component> resolveSelector(Collection<? extends Entity> selector, TranslatableComponent.Builder single, TranslatableComponent.Builder multiple) {
        if (selector.size() == 1) {
            return Pair.of(single, Component.text(selector.iterator().next().getName()));
        } else {
            return Pair.of(multiple, Component.text(selector.size()));
        }
    }

    @Override
    public BukkitCraftEngine plugin() {
        return (BukkitCraftEngine) super.plugin();
    }
}
