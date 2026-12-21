package net.momirealms.craftengine.bukkit.attribute.damage;

import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.attribute.BukkitAttributeManager;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.plugin.listener.AbstractListener;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.bukkit.util.EntityUtils;
import net.momirealms.craftengine.core.attribute.damage.DamageIndicator;
import net.momirealms.craftengine.core.attribute.damage.DamageVisibility;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.context.parameter.DirectContextParameters;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;

import java.util.ArrayList;
import java.util.List;

public final class EntityDamageListener extends AbstractListener {
    private final BukkitAttributeManager manager;

    public EntityDamageListener(BukkitAttributeManager manager) {
        this.manager = manager;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDamage(EntityDamageEvent event) {
        BukkitDamageEvent damageEvent = null;
        if (Config.enableAttributeSystem() && this.manager.hasDamageRules()) {
            damageEvent = new BukkitDamageEvent(event);
            this.manager.processDamageEvent(damageEvent);
            if (event.isCancelled()) {
                return;
            }
        }
        if (Config.enableDamageIndicator()
                && event instanceof EntityDamageByEntityEvent e
                && event.getEntity() instanceof LivingEntity victim) {
            Player attacker;
            Entity damager = e.getDamager();
            if (damager instanceof Player player) {
                attacker = player;
            } else if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Player shooter) {
                attacker = shooter;
            } else {
                return;
            }
            BukkitServerPlayer attackerUser = BukkitAdaptor.adapt(attacker);
            if (attackerUser == null) {
                return;
            }
            List<net.momirealms.craftengine.core.entity.player.Player> viewers = new ArrayList<>();
            if (attackerUser.damageVisibility() != DamageVisibility.NONE) {
                viewers.add(attackerUser);
            }
            for (BukkitServerPlayer user : EntityUtils.getTrackedBySet(victim, BukkitAdaptor::adapt)) {
                if (user == null || user.damageVisibility() != DamageVisibility.ALL) {
                    continue;
                }
                viewers.add(user);
            }
            if (viewers.isEmpty()) {
                return;
            }
            BukkitDamageEvent hit = damageEvent != null ? damageEvent : new BukkitDamageEvent(event);
            List<net.momirealms.craftengine.core.entity.player.Player> coreViewers = List.copyOf(viewers);
            if (Config.delayDamageIndicatorOneTick()) {
                BukkitCraftEngine.instance().scheduler().platform().runDelayed(() -> {
                    if (!event.isCancelled()) {
                        hit.context().contexts().withParameter(DirectContextParameters.DAMAGE, hit.damage());
                        hit.initFinalDamage();
                        this.displayIndicators(attackerUser, coreViewers, hit);
                    }
                }, null, victim);
            } else {
                if (!hit.context().contexts().has(DirectContextParameters.FINAL_DAMAGE)) {
                    hit.initFinalDamage();
                }
                this.displayIndicators(attackerUser, coreViewers, hit);
            }
        }
    }

    private void displayIndicators(BukkitServerPlayer attacker, List<net.momirealms.craftengine.core.entity.player.Player> viewers, BukkitDamageEvent hit) {
        for (DamageIndicator scheme : Config.damageIndicatorSchemes()) {
            scheme.display(attacker, hit.victim(), viewers, hit.context());
        }
    }
}
