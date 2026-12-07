package net.momirealms.craftengine.bukkit.entity.listener;

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import net.momirealms.craftengine.bukkit.entity.BukkitEntityManager;
import net.momirealms.craftengine.bukkit.entity.CustomEntity;
import net.momirealms.craftengine.bukkit.plugin.listener.AbstractListener;
import net.momirealms.craftengine.core.entity.EntityTypeKeys;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;

public final class PaperEntityAttackListener extends AbstractListener {
    private final BukkitEntityManager manager;

    public PaperEntityAttackListener(BukkitEntityManager manager) {
        this.manager = manager;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerAttack(PrePlayerAttackEntityEvent event) {
        if (CraftEntityProxy.INSTANCE.getEntity(event.getAttacked()) instanceof CustomEntity entity
                && !entity.baseType().equals(EntityTypeKeys.INTERACTION)
                && this.manager.handlePlayerAttack(entity, event.getPlayer())) {
            event.setCancelled(true);
        }
    }
}
