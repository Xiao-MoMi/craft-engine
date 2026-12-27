package net.momirealms.craftengine.bukkit.entity.seat;

import net.momirealms.craftengine.bukkit.entity.furniture.DismountListener1_20;
import net.momirealms.craftengine.bukkit.entity.furniture.listener.DismountListener1_20_3;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.EntityUtils;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.core.entity.seat.SeatManager;
import net.momirealms.craftengine.core.plugin.logger.Debugger;
import net.momirealms.craftengine.core.util.VersionHelper;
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
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class BukkitSeatManager implements SeatManager, Listener {
    private static BukkitSeatManager instance;
    public static final NamespacedKey SEAT_KEY = KeyUtils.toNamespacedKey(SeatManager.SEAT_KEY);
    public static final NamespacedKey SEAT_EXTRA_DATA_KEY = KeyUtils.toNamespacedKey(SeatManager.SEAT_EXTRA_DATA_KEY);
    private final BukkitCraftEngine plugin;
    private final Listener dismountListener;
    private final Set<UUID> dismountingSeats = ConcurrentHashMap.newKeySet();

    public BukkitSeatManager(BukkitCraftEngine plugin) {
        this.plugin = plugin;
        this.dismountListener = VersionHelper.isOrAbove1_20_3 ? new DismountListener1_20_3(this::handleDismount) : new DismountListener1_20(this::handleDismount);
        instance = this;
    }

    public CompoundTag getSeatExtraData(Entity entity) {
        if (!isSeatEntityType(entity)) {
            throw new IllegalArgumentException("Entity is not a seat");
        }
        byte[] bytes = entity.getPersistentDataContainer().get(SEAT_EXTRA_DATA_KEY, PersistentDataType.BYTE_ARRAY);
        try {
            return NBT.fromBytes(bytes);
        } catch (IOException e) {
            throw new RuntimeException("Failed to read extra data from seat", e);
        }
    }

    private void handleDismount(Player player, @NotNull Entity dismounted) {
        if (!isSeatEntityType(dismounted)) return;
        tryLeavingSeat(player, dismounted);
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
                    tryLeavingSeat(player, vehicle);
                } catch (Throwable t) {
                    Debugger.COMMON.warn(() -> "Failed to leave seat for player " + player.getName(), t);
                }
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        Entity entity = player.getVehicle();
        if (entity == null) {
            return;
        }
        if (this.isSeatEntityType(entity) && entity.getPersistentDataContainer().has(SEAT_KEY)) {
            this.removeSeat(entity);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        Entity entity = player.getVehicle();
        if (entity == null) return;
        if (this.isSeatEntityType(entity)) {
            this.tryLeavingSeat(player, entity);
        }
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

    private void tryLeavingSeat(@NotNull Player player, @NotNull Entity seat) {
        if (!seat.getPersistentDataContainer().has(SEAT_KEY)) {
            return;
        }
        UUID seatId = seat.getUniqueId();
        if (!this.dismountingSeats.add(seatId)) {
            return;
        }
        try {
            Location location = seat.getLocation();
            if (seat instanceof ArmorStand) {
                location.add(0, 0.3875,0);
            } else {
                location.add(0,-0.35,0);
            }
            seat.remove();
            location.add(0, 0.301, 0); // 防止座椅较低卡进地下
            EntityUtils.safeDismount(player, location);
        } finally {
            seat.getPersistentDataContainer().remove(SEAT_KEY);
            this.dismountingSeats.remove(seatId);
        }
    }

    private void removeSeat(@NotNull Entity seat) {
        UUID seatId = seat.getUniqueId();
        if (!this.dismountingSeats.add(seatId)) {
            return;
        }
        try {
            seat.remove();
        } finally {
            seat.getPersistentDataContainer().remove(SEAT_KEY);
            this.dismountingSeats.remove(seatId);
        }
    }

    public static BukkitSeatManager instance() {
        return instance;
    }
}
