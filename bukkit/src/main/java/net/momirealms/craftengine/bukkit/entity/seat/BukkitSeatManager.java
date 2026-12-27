package net.momirealms.craftengine.bukkit.entity.seat;

import net.momirealms.craftengine.bukkit.entity.furniture.DismountListener1_20;
import net.momirealms.craftengine.bukkit.entity.furniture.listener.DismountListener1_20_3;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.EntityUtils;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.core.entity.seat.SeatManager;
import net.momirealms.craftengine.core.plugin.logger.Debugger;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerPlayerProxy;
import net.momirealms.sparrow.nbt.CompoundTag;
import net.momirealms.sparrow.nbt.NBT;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

public final class BukkitSeatManager implements SeatManager, Listener {
    private static BukkitSeatManager instance;
    public static final NamespacedKey SEAT_KEY = KeyUtils.toNamespacedKey(SeatManager.SEAT_KEY);
    public static final NamespacedKey SEAT_EXTRA_DATA_KEY = KeyUtils.toNamespacedKey(SeatManager.SEAT_EXTRA_DATA_KEY);
    private final BukkitCraftEngine plugin;
    private final Listener dismountListener;

    public BukkitSeatManager(BukkitCraftEngine plugin) {
        this.plugin = plugin;
        this.dismountListener = VersionHelper.isOrAbove1_20_3 ? new DismountListener1_20_3(this::handleDismount) : new DismountListener1_20(this::handleDismount);
        instance = this;
    }

    public CompoundTag getSeatExtraData(Entity entity) {
        if (!this.isSeatEntityType(entity)) {
            throw new IllegalArgumentException("Entity is not a seat");
        }
        byte[] bytes = entity.getPersistentDataContainer().get(SEAT_EXTRA_DATA_KEY, PersistentDataType.BYTE_ARRAY);
        try {
            return NBT.fromBytes(bytes);
        } catch (IOException e) {
            throw new RuntimeException("Failed to read extra data from seat", e);
        }
    }

    @Override
    public void delayedInit() {
        Bukkit.getPluginManager().registerEvents(this.dismountListener, this.plugin.javaPlugin());
        Bukkit.getPluginManager().registerEvents(this, this.plugin.javaPlugin());
    }

    @Override
    public void disable() {
        HandlerList.unregisterAll(this.dismountListener);
        for (Player player : Bukkit.getOnlinePlayers()) {
            Entity vehicle = player.getVehicle();
            if (vehicle != null) {
                try {
                    this.handleDismount(player, vehicle);
                } catch (Throwable t) {
                    Debugger.COMMON.warn(() -> "Failed to leave seat for player " + player.getName(), t);
                }
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlayerQuit(PlayerQuitEvent event) {
        this.leaveSeat(event.getPlayer());
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    public void onPlayerDeath(PlayerDeathEvent event) {
        this.leaveSeat(event.getEntity());
    }

    // do not allow players to put item on seats
    @EventHandler(ignoreCancelled = true, priority = EventPriority.LOWEST)
    public void onInteractArmorStand(PlayerInteractAtEntityEvent event) {
        Entity clicked = event.getRightClicked();
        if (clicked instanceof ArmorStand armorStand) {
            if (!armorStand.getPersistentDataContainer().has(SEAT_KEY)) return;
            event.setCancelled(true);
        }
    }

    private boolean isSeatEntityType(Entity entity) {
        return (entity instanceof ArmorStand || entity instanceof ItemDisplay);
    }

    private boolean isSeat(Entity entity) {
        return this.isSeatEntityType(entity) && entity.getPersistentDataContainer().has(SEAT_KEY);
    }

    private void leaveSeat(Player player) {
        Entity seat = player.getVehicle();
        if (seat == null || !this.isSeat(seat)) {
            return;
        }
        player.leaveVehicle();
        // 下车被取消时座椅仍然存在，移除座椅触发的下车事件也可能再次被取消。
        if (seat.isValid()) {
            seat.remove();
        }
        if (seat.equals(player.getVehicle())) {
            player.leaveVehicle();
        }
    }

    private void handleDismount(@NotNull Player player, @NotNull Entity seat) {
        if (!this.isSeat(seat)) {
            return;
        }
        Location location = ServerPlayerProxy.INSTANCE.hasDisconnected(CraftEntityProxy.INSTANCE.getEntity(player)) ? null : seat.getLocation();
        if (seat.isValid()) {
            seat.remove();
        }
        if (location != null && player.getVehicle() == null) {
            location.add(0, seat instanceof ArmorStand ? 0.3875 : -0.35, 0);
            location.add(0, 0.301, 0); // 防止座椅较低卡进地下
            EntityUtils.safeDismount(player, location);
        }
    }

    public static BukkitSeatManager instance() {
        return instance;
    }
}
