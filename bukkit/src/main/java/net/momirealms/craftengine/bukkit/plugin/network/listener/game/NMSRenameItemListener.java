package net.momirealms.craftengine.bukkit.plugin.network.listener.game;

import net.momirealms.craftengine.bukkit.plugin.ui.BukkitUiWindow;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.plugin.network.NetWorkUser;
import net.momirealms.craftengine.core.plugin.network.event.NMSPacketEvent;
import net.momirealms.craftengine.core.plugin.network.listener.NMSPacketListener;
import net.momirealms.craftengine.core.plugin.ui.UiInput;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ServerboundRenameItemPacketProxy;

public final class NMSRenameItemListener implements NMSPacketListener {
    public static final NMSPacketListener INSTANCE = new NMSRenameItemListener();

    private NMSRenameItemListener() {
    }

    @Override
    public void onPacketReceive(NetWorkUser user, NMSPacketEvent event, Object packet) {
        BukkitUiWindow window = ((BukkitServerPlayer) user).uiWindow();
        if (window != null && window.anvil()) {
            String name = ServerboundRenameItemPacketProxy.INSTANCE.getName(packet);
            if (window.offer(new UiInput.Rename(name))) {
                event.setCancelled(true);
            }
        }
    }
}
