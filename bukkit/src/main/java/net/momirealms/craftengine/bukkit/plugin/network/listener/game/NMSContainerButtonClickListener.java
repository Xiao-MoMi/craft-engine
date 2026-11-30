package net.momirealms.craftengine.bukkit.plugin.network.listener.game;

import net.momirealms.craftengine.bukkit.plugin.ui.BukkitUiWindow;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.plugin.network.NetWorkUser;
import net.momirealms.craftengine.core.plugin.network.event.NMSPacketEvent;
import net.momirealms.craftengine.core.plugin.network.listener.NMSPacketListener;
import net.momirealms.craftengine.core.plugin.ui.UiInput;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ServerboundContainerButtonClickPacketProxy;

public final class NMSContainerButtonClickListener implements NMSPacketListener {
    public static final NMSPacketListener INSTANCE = new NMSContainerButtonClickListener();

    private NMSContainerButtonClickListener() {
    }

    @Override
    public void onPacketReceive(NetWorkUser user, NMSPacketEvent event, Object packet) {
        BukkitUiWindow window = ((BukkitServerPlayer) user).uiWindow();
        if (window == null) {
            return;
        }
        ServerboundContainerButtonClickPacketProxy proxy = ServerboundContainerButtonClickPacketProxy.INSTANCE;
        if (window.containerId() == proxy.getContainerId(packet) && window.offer(new UiInput.Button(proxy.getButtonId(packet)))) {
            event.setCancelled(true);
        }
    }
}
