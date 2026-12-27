package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.plugin.command.TargetCommand;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.CommandContext;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.gui.GuiElementMissingException;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import net.momirealms.craftengine.proxy.minecraft.world.entity.player.PlayerProxy;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;

public abstract class PlayerTargetCommand extends TargetCommand {

    protected PlayerTargetCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    protected final void applyToPlayer(CommandContext context, Player player, Function<BukkitServerPlayer, Component> action) {
        this.runForEntity(context, player, target -> {
            BukkitServerPlayer online = onlinePlayer(target);
            return online == null ? Outcome.SKIPPED : Outcome.success(action.apply(online));
        });
    }

    protected final void applyToPlayers(CommandContext context, Collection<Player> players, Function<BukkitServerPlayer, CompletableFuture<Outcome>> action, Function<Component, Component> success) {
        Component target = players.size() == 1 ? Component.text(players.iterator().next().getName()) : Component.text(players.size());
        this.applyToEntities(context, players, player -> {
            BukkitServerPlayer online = onlinePlayer(player);
            return online == null ? CompletableFuture.completedFuture(Outcome.SKIPPED) : action.apply(online);
        }, (size, count) -> Outcome.success(success.apply(target)));
    }

    protected final void openMenus(CommandContext context, Collection<Player> players, Consumer<BukkitServerPlayer> open) {
        this.applyToEntities(context, players, player -> {
            BukkitServerPlayer online = onlinePlayer(player);
            if (online == null) {
                return CompletableFuture.completedFuture(Outcome.SKIPPED);
            }
            try {
                Object handle = online.minecraftPlayer();
                Object previous = PlayerProxy.INSTANCE.getContainerMenu(handle);
                open.accept(online);
                return CompletableFuture.completedFuture(PlayerProxy.INSTANCE.getContainerMenu(handle) == previous ? Outcome.FAILED : Outcome.SUCCESS);
            } catch (GuiElementMissingException e) {
                return CompletableFuture.completedFuture(Outcome.failure(MessageConstants.COMMAND_ITEM_BROWSER_MISSING_ELEMENT.arguments(Component.text(e.getElement().asString()))));
            }
        }, (size, count) -> Outcome.SUCCESS);
    }

    @Nullable
    private static BukkitServerPlayer onlinePlayer(Player player) {
        BukkitServerPlayer online = BukkitAdaptor.adapt(player);
        return online == null || online.platformPlayer() != player ? null : online;
    }
}
