package net.momirealms.craftengine.bukkit.entity.furniture.listener;

import io.papermc.paper.event.player.PlayerTrackEntityEvent;
import io.papermc.paper.event.player.PlayerUntrackEntityEvent;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurnitureManager;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

public final class PaperFurnitureEventListener implements Listener {

    // 以下是「某个玩家」开始/结束观察，不是家具本身的加载/卸载。
    // 单实体补载发生较晚时，最初的 PlayerTrackEntityEvent 可能尚查不到家具映射；
    // 补发 AddEntity 包修复网络侧显示，不会重新触发这个 Bukkit 玩家事件。
    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    public void onTrackFurniture(PlayerTrackEntityEvent event) {
        if (event.getEntity() instanceof ItemDisplay furnitureEntity) {
            int entityId = furnitureEntity.getEntityId();
            BukkitFurniture furniture = BukkitFurnitureManager.instance().loadedFurnitureByMetaEntityId(entityId);
            if (furniture == null) return;
            BukkitServerPlayer serverPlayer = BukkitAdaptor.adapt(event.getPlayer());
            if (serverPlayer == null) return;
            furniture.controller.onPlayerTrack(serverPlayer);
        }
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    public void onUntrackFurniture(PlayerUntrackEntityEvent event) {
        if (event.getEntity() instanceof ItemDisplay furnitureEntity) {
            int entityId = furnitureEntity.getEntityId();
            BukkitFurniture furniture = BukkitFurnitureManager.instance().loadedFurnitureByMetaEntityId(entityId);
            if (furniture == null) return;
            BukkitServerPlayer serverPlayer = BukkitAdaptor.adapt(event.getPlayer());
            if (serverPlayer == null) return;
            furniture.controller.onPlayerUntrack(serverPlayer);
        }
    }
}
