package net.momirealms.craftengine.bukkit.item;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Scheduler;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.plugin.agent.ItemUseAgent;
import net.momirealms.craftengine.bukkit.plugin.network.BukkitNetworkManager;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.behavior.EmptyItemBehavior;
import net.momirealms.craftengine.core.item.behavior.ItemBehavior;
import net.momirealms.craftengine.core.item.behavior.ItemUseEndReason;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerPlayerProxy;
import net.momirealms.craftengine.proxy.minecraft.world.InteractionHandProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.LivingEntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.item.ItemStackProxy;

import java.time.Duration;

public final class ItemUseTracker {
    private final Cache<Object, Use> active = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofMinutes(5))
            .scheduler(Scheduler.systemScheduler())
            .build();

    public void handle(Object entity, int action) {
        // 暂时只处理玩家
        if (!ServerPlayerProxy.CLASS.isInstance(entity)) {
            return;
        }
        try {
            switch (action) {
                case ItemUseAgent.USE_START -> this.start(entity);
                case ItemUseAgent.USE_STOP -> this.end(entity);
                case ItemUseAgent.USE_RELEASE -> this.markReleased(entity);
                case ItemUseAgent.USE_RELEASE_EXIT -> this.setReason(entity, ItemUseEndReason.INTERRUPTED);
                case ItemUseAgent.USE_COMPLETE -> this.setReason(entity, ItemUseEndReason.COMPLETED);
            }
        } catch (Throwable t) {
            BukkitCraftEngine.instance().logger().warn("Failed to dispatch item use callback", t);
        }
    }

    private void start(Object entity) {
        Object stack = LivingEntityProxy.INSTANCE.getUseItem(entity);
        if (ItemStackProxy.INSTANCE.isEmpty(stack) || this.active.getIfPresent(entity) != null) {
            return;
        }
        Item item = ItemStackUtils.wrap(stack);
        ItemBehavior behavior = item.getBehavior().orElse(null);
        if (behavior == null || behavior == EmptyItemBehavior.INSTANCE) {
            return;
        }
        Player player = BukkitNetworkManager.instance().getOnlineUser(EntityProxy.INSTANCE.getUUID(entity));
        if (player == null) {
            return;
        }
        InteractionHand hand = LivingEntityProxy.INSTANCE.getUsedItemHand(entity) == InteractionHandProxy.MAIN_HAND ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        Use use = new Use(player, hand, item.copy(), behavior, EntityProxy.INSTANCE.tickCount(entity));
        this.active.put(entity, use);
        behavior.onUseStart(player, hand, item);
    }

    private void markReleased(Object entity) {
        Use use = this.active.getIfPresent(entity);
        if (use != null && EntityProxy.INSTANCE.isAlive(entity) && use.item.id().equals(use.player.getItemInHand(use.hand).id())) {
            use.reason = ItemUseEndReason.RELEASED;
        }
    }

    private void setReason(Object entity, ItemUseEndReason reason) {
        Use use = this.active.getIfPresent(entity);
        if (use != null) {
            use.reason = reason;
        }
    }

    private void end(Object entity) {
        // Detach before invoking the behavior so it can immediately start a new use.
        Use use = this.active.asMap().remove(entity);
        if (use != null) {
            int ticks = Math.max(0, EntityProxy.INSTANCE.tickCount(entity) - use.startTick);
            use.behavior.onUseEnd(use.player, use.hand, use.item, ticks, use.reason);
        }
    }

    public void clear() {
        this.active.invalidateAll();
    }

    private static final class Use {
        private final Player player;
        private final InteractionHand hand;
        private final Item item;
        private final ItemBehavior behavior;
        private final int startTick;
        private ItemUseEndReason reason = ItemUseEndReason.INTERRUPTED;

        private Use(Player player, InteractionHand hand, Item item, ItemBehavior behavior, int startTick) {
            this.player = player;
            this.hand = hand;
            this.item = item;
            this.behavior = behavior;
            this.startTick = startTick;
        }
    }
}
