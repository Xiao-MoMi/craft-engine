package net.momirealms.craftengine.bukkit.entity.listener;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;
import net.momirealms.craftengine.bukkit.entity.BukkitEntityManager;
import net.momirealms.craftengine.bukkit.plugin.listener.AbstractListener;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;

public final class PaperEntityLifecycleListener extends AbstractListener {
    private final BukkitEntityManager manager;

    public PaperEntityLifecycleListener(BukkitEntityManager manager) {
        this.manager = manager;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onEntityAdd(EntityAddToWorldEvent event) {
        this.manager.handleEntityWorldChange(CraftEntityProxy.INSTANCE.getEntity(event.getEntity()), true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onEntityRemove(EntityRemoveFromWorldEvent event) {
        this.manager.handleEntityWorldChange(CraftEntityProxy.INSTANCE.getEntity(event.getEntity()), false);
    }
}
