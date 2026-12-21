package net.momirealms.craftengine.bukkit.entity.listener;

import net.momirealms.craftengine.bukkit.entity.BukkitEntityManager;
import net.momirealms.craftengine.bukkit.entity.CustomEntity;
import net.momirealms.craftengine.bukkit.entity.CustomMob;
import net.momirealms.craftengine.bukkit.plugin.listener.AbstractListener;
import net.momirealms.craftengine.core.entity.EntityDefinition;
import net.momirealms.craftengine.core.entity.EntityTypeKeys;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityTransformEvent;

public final class EntityListener extends AbstractListener {
    private final BukkitEntityManager manager;

    public EntityListener(BukkitEntityManager manager) {
        this.manager = manager;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityTransform(EntityTransformEvent event) {
        if (CraftEntityProxy.INSTANCE.getEntity(event.getEntity()) instanceof CustomMob mob) {
            EntityDefinition definition = this.manager.getDefinitionOrNull(mob);
            if (definition == null || definition.settings().preventTransformation()) {
                event.setCancelled(true);
            }
        }
    }

    // 专门监听交互实体的
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInteractionAttack(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player player
                && event.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK
                && CraftEntityProxy.INSTANCE.getEntity(event.getEntity()) instanceof CustomEntity entity
                && entity.baseType().equals(EntityTypeKeys.INTERACTION)
                && this.manager.handlePlayerAttack(entity, player)) {
            event.setCancelled(true);
        }
    }
}
