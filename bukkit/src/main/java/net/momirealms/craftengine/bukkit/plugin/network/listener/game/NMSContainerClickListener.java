package net.momirealms.craftengine.bukkit.plugin.network.listener.game;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.momirealms.craftengine.bukkit.plugin.injector.HashedStackGenerator;
import net.momirealms.craftengine.bukkit.plugin.ui.BukkitUiWindow;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.network.NetWorkUser;
import net.momirealms.craftengine.core.plugin.network.event.NMSPacketEvent;
import net.momirealms.craftengine.core.plugin.network.listener.NMSPacketListener;
import net.momirealms.craftengine.core.plugin.ui.UiInput;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ServerboundContainerClickPacketProxy;

public final class NMSContainerClickListener implements NMSPacketListener {
    public static final NMSPacketListener INSTANCE = new NMSContainerClickListener();

    private NMSContainerClickListener() {}

    @Override
    public void onPacketReceive(NetWorkUser user, NMSPacketEvent event, Object packet) {
        BukkitServerPlayer player = (BukkitServerPlayer) user;
        BukkitUiWindow window = player.uiWindow();
        if (window != null) {
            ServerboundContainerClickPacketProxy proxy = ServerboundContainerClickPacketProxy.INSTANCE;
            if (window.containerId() == proxy.getContainerId(packet)) {
                int slot = VersionHelper.isOrAbove1_21_5 ? proxy.getSlot(packet) : proxy.getLegacySlot(packet);
                int button = VersionHelper.isOrAbove1_21_5 ? proxy.getButton(packet) : proxy.getLegacyButton(packet);
                Enum<?> action = VersionHelper.isOrAbove26_1 ? proxy.getContainerInput(packet) : proxy.getClickType(packet);
                if (window.offer(new UiInput.Click(proxy.getStateId(packet), slot, button, UiInput.Action.valueOf(action.name())))) {
                    event.setCancelled(true);
                    return;
                }
            }
        }
        if (!VersionHelper.isOrAbove1_21_5 || Config.disableItemOperations()) {
            return;
        }
        if (!VersionHelper.PREMIUM && !Config.interceptItem()) {
            return;
        }
        Int2ObjectMap<Object> changedSlots = ServerboundContainerClickPacketProxy.INSTANCE.getChangedSlots(packet);
        Int2ObjectMap<Object> newChangedSlots = new Int2ObjectOpenHashMap<>(changedSlots.size());
        for (Int2ObjectMap.Entry<Object> entry : changedSlots.int2ObjectEntrySet()) {
            newChangedSlots.put(entry.getIntKey(), HashedStackGenerator.create(entry.getValue(), player));
        }
        Object carriedItem = HashedStackGenerator.create(ServerboundContainerClickPacketProxy.INSTANCE.getCarriedItem(packet), player);
        ServerboundContainerClickPacketProxy.INSTANCE.setCarriedItem(packet, carriedItem);
        ServerboundContainerClickPacketProxy.INSTANCE.setChangedSlots(packet, Int2ObjectMaps.unmodifiable(newChangedSlots));
    }
}
