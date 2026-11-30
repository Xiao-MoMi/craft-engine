package net.momirealms.craftengine.bukkit.plugin.ui;

import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.plugin.ui.UiInput;
import net.momirealms.craftengine.core.plugin.ui.UiManager;
import net.momirealms.craftengine.core.plugin.ui.UiWindow;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.minecraft.world.entity.player.PlayerProxy;
import net.momirealms.craftengine.proxy.minecraft.world.inventory.AbstractContainerMenuProxy;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.jetbrains.annotations.NotNull;

import java.util.function.Consumer;

public final class BukkitUiManager implements UiManager, Listener {
    private final BukkitCraftEngine engine;

    public BukkitUiManager(BukkitCraftEngine engine) {
        this.engine = engine;
    }

    @Override
    public void delayedInit() {
        Bukkit.getPluginManager().registerEvents(this, this.engine.javaPlugin());
    }

    public UiWindow bind(@NotNull Player player, @NotNull Consumer<? super UiInput> handler) {
        boolean ownsPlayer = VersionHelper.hasFoliaPatch ? Bukkit.isOwnedByCurrentRegion(player) : Bukkit.isPrimaryThread();
        if (!ownsPlayer) {
            throw new IllegalStateException("Bind the window on the viewer's thread");
        }
        BukkitServerPlayer viewer = BukkitAdaptor.adapt(player);
        Object serverPlayer = viewer.minecraftPlayer();
        Object menu = PlayerProxy.INSTANCE.getContainerMenu(serverPlayer);
        if (menu == PlayerProxy.INSTANCE.getInventoryMenu(serverPlayer)) {
            throw new IllegalStateException("Open a container before binding window input");
        }
        BukkitUiWindow window = new BukkitUiWindow(viewer, menu, AbstractContainerMenuProxy.INSTANCE.getContainerId(menu), handler);
        viewer.bindUiWindow(window);
        return window;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent event) {
        BukkitServerPlayer viewer = this.engine.networkManager().getOnlineUser(event.getPlayer().getUniqueId());
        BukkitUiWindow window = viewer == null ? null : viewer.uiWindow();
        if (window != null && window.view() == event.getView()) {
            window.retire();
        }
    }

    @Override
    public void disable() {
        HandlerList.unregisterAll(this);
        if (this.engine.networkManager() != null) {
            for (BukkitServerPlayer viewer : this.engine.networkManager().onlineUsers()) {
                viewer.retireUiWindow();
            }
        }
    }
}
