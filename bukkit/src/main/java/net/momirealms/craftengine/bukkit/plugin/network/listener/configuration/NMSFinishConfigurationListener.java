package net.momirealms.craftengine.bukkit.plugin.network.listener.configuration;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.plugin.network.configuration.ConfigurationTasks;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.plugin.network.NetWorkUser;
import net.momirealms.craftengine.core.plugin.network.event.NMSPacketEvent;
import net.momirealms.craftengine.core.plugin.network.listener.NMSPacketListener;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.minecraft.network.ConnectionProxy;
import net.momirealms.craftengine.proxy.minecraft.server.network.ServerCommonPacketListenerImplProxy;
import net.momirealms.craftengine.proxy.minecraft.server.network.ServerConfigurationPacketListenerImplProxy;

public final class NMSFinishConfigurationListener implements NMSPacketListener {
    public static final NMSPacketListener INSTANCE = VersionHelper.isOrAbove1_20_2 ? new NMSFinishConfigurationListener() : null;

    private NMSFinishConfigurationListener() {}

    @Override
    public void onPacketSend(NetWorkUser user, NMSPacketEvent event, Object packet) {
        BukkitServerPlayer player = (BukkitServerPlayer) user;
        if (!player.isConfiguring()) {
            return;
        }
        boolean held = player.configurationTasks() != null;
        if (!player.shouldProcessFinishConfiguration() && !held) {
            return;
        }
        Object listener = ConnectionProxy.INSTANCE.getPacketListener(player.connection());
        if (!ServerConfigurationPacketListenerImplProxy.CLASS.isInstance(listener)) {
            return;
        }
        if (held) {
            hold(event, listener);
            return;
        }

        player.setShouldProcessFinishConfiguration(false);
        try {
            ConfigurationTasks tasks = ConfigurationTasks.collect(player);
            if (tasks == null) {
                return;
            }

            hold(event, listener);
            player.setConfigurationTasks(tasks);
            player.clearConfigurationDialog();
            tasks.start(() -> player.plugin().scheduler().platform().run(() -> resume(player, tasks, listener, packet)));
        } catch (Throwable cause) {
            event.setCancelled(true);
            fail(player, cause);
        }
    }

    private static void hold(NMSPacketEvent event, Object listener) {
        // Sending a terminal packet already stopped keep-alives, even when we cancel the write.
        event.setCancelled(true);
        if (VersionHelper.isOrAbove1_20_5) {
            ServerCommonPacketListenerImplProxy.INSTANCE.setClosed(listener, false);
        }
    }

    private static void resume(BukkitServerPlayer player, ConfigurationTasks tasks, Object listener, Object packet) {
        if (player.configurationTasks() != tasks || !player.isConfiguring() || ConnectionProxy.INSTANCE.getPacketListener(player.connection()) != listener) {
            return;
        }
        player.setConfigurationTasks(null);
        try {
            // The client's acknowledgement finishes the original JoinWorldTask.
            ServerCommonPacketListenerImplProxy.INSTANCE.sendPacket(listener, packet);
        } catch (Throwable cause) {
            fail(player, cause);
        }
    }

    private static void fail(BukkitServerPlayer player, Throwable cause) {
        player.plugin().logger().warn("Failed to configure " + player.name(), cause);
        player.kick(Component.translatable("multiplayer.disconnect.configuration_error"));
    }
}
