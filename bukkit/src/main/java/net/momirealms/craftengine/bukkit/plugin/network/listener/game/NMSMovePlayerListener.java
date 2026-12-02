package net.momirealms.craftengine.bukkit.plugin.network.listener.game;

import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.network.NetWorkUser;
import net.momirealms.craftengine.core.plugin.network.event.NMSPacketEvent;
import net.momirealms.craftengine.core.plugin.network.listener.NMSPacketListener;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ServerboundMovePlayerPacketProxy;

public final class NMSMovePlayerListener implements NMSPacketListener {
    public static final NMSPacketListener INSTANCE = new NMSMovePlayerListener();

    private NMSMovePlayerListener() {
    }

    @Override
    public void onPacketReceive(NetWorkUser user, NMSPacketEvent event, Object packet) {
        if (Config.miningPredictionInterval() <= 0) {
            return;
        }
        BukkitServerPlayer player = (BukkitServerPlayer) user;
        player.markMiningTargetPending();
    }
}
