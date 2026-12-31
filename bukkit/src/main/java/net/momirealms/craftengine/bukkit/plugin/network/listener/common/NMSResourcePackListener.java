package net.momirealms.craftengine.bukkit.plugin.network.listener.common;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.pack.ResourcePackConfigurationTask;
import net.momirealms.craftengine.bukkit.plugin.network.configuration.ConfigurationTasks;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.pack.host.ResourcePackResponseAction;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.logger.Debugger;
import net.momirealms.craftengine.core.plugin.network.ConnectionState;
import net.momirealms.craftengine.core.plugin.network.NetWorkUser;
import net.momirealms.craftengine.core.plugin.network.event.NMSPacketEvent;
import net.momirealms.craftengine.core.plugin.network.listener.NMSPacketListener;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.minecraft.network.ConnectionProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.common.ClientboundResourcePackPushPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.common.ServerboundResourcePackPacketProxy;

import java.util.UUID;

public final class NMSResourcePackListener implements NMSPacketListener {
    public static final NMSPacketListener INSTANCE = new NMSResourcePackListener();

    private NMSResourcePackListener() {}

    @Override
    public void onPacketSend(NetWorkUser user, NMSPacketEvent event, Object packet) {
        Debugger.RESOURCE_PACK.debug(() -> {
            UUID id = VersionHelper.isOrAbove1_20_3 ? ClientboundResourcePackPushPacketProxy.INSTANCE.getId(packet) : null;
            return "[RP-TRACE] player=" + user.name() + " connection=" + user.nettyChannel().id().asShortText()
                    + " PACK_PUSH id=" + id + " state=" + user.encoderState()
                    + " ceOwned=" + (id == null ? "unknown" : user.isResourcePackLoading(id));
        });
    }

    @Override
    public void onPacketReceive(NetWorkUser user, NMSPacketEvent event, Object packet) {
        Debugger.RESOURCE_PACK.debug(() -> {
            UUID id = VersionHelper.isOrAbove1_20_3 ? ServerboundResourcePackPacketProxy.INSTANCE.getId(packet) : null;
            return "[RP-TRACE] player=" + user.name() + " connection=" + user.nettyChannel().id().asShortText()
                    + " PACK_STATUS_IN id=" + id + " action=" + ServerboundResourcePackPacketProxy.INSTANCE.getAction(packet).name()
                    + " state=" + user.decoderState() + " ceOwned=" + (id == null ? "unknown" : user.isResourcePackLoading(id));
        });
        UUID id = VersionHelper.isOrAbove1_20_3 ? ServerboundResourcePackPacketProxy.INSTANCE.getId(packet) : null;
        boolean owned = id == null || user.isResourcePackLoading(id);
        ResourcePackResponseAction action = ResourcePackResponseAction.byOrdinal(ServerboundResourcePackPacketProxy.INSTANCE.getAction(packet).ordinal());
        if (user.decoderState() == ConnectionState.CONFIGURATION) {
            BukkitServerPlayer player = (BukkitServerPlayer) user;
            ConfigurationTasks tasks = player.configurationTasks();
            if (tasks == null) {
                if (owned && !player.isConfiguring()) {
                    event.setCancelled(true);
                }
                return;
            }
            // Vanilla's configuration handler would try to finish a pack task while JoinWorldTask is active.
            event.setCancelled(true);
            if (!owned) {
                Object listener = ConnectionProxy.INSTANCE.getPacketListener(player.connection());
                player.plugin().scheduler().platform().run(() -> {
                    if (player.configurationTasks() == tasks && player.isConfiguring() && ConnectionProxy.INSTANCE.getPacketListener(player.connection()) == listener) {
                        try {
                            ResourcePackConfigurationTask.handleCommonResponse(player, listener, action, packet);
                        } catch (Throwable cause) {
                            player.plugin().logger().warn("Failed to handle resource pack response for " + player.name(), cause);
                        }
                    }
                });
            } else if (tasks.currentAction() instanceof ResourcePackConfigurationTask packs) {
                packs.handleResponse(id, action, packet);
            }
            return;
        }
        if (owned && action.shouldDisconnect(Config.kickOnDeclined(), Config.kickOnFailedApply())) {
            user.kick(Component.translatable("multiplayer.requiredTexturePrompt.disconnect"));
        }
    }
}
