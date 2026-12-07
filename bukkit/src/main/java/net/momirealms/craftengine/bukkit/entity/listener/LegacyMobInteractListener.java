package net.momirealms.craftengine.bukkit.entity.listener;

import net.momirealms.craftengine.bukkit.entity.BukkitEntityManager;
import net.momirealms.craftengine.bukkit.entity.CustomMob;
import net.momirealms.craftengine.bukkit.plugin.listener.AbstractListener;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;

public final class LegacyMobInteractListener extends AbstractListener {
    private final BukkitEntityManager manager;

    public LegacyMobInteractListener(BukkitEntityManager manager) {
        this.manager = manager;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInteract(PlayerInteractEntityEvent event) {
        if (CraftEntityProxy.INSTANCE.getEntity(event.getRightClicked()) instanceof CustomMob entity) {
            InteractionHand hand = event.getHand() == EquipmentSlot.HAND ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
            if (this.manager.handlePlayerInteract(entity, event.getPlayer(), hand)) {
                event.setCancelled(true);
            }
        }
    }
}
