package net.momirealms.craftengine.bukkit.plugin.network.listener.common;

import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.bukkit.util.RegistryOps;
import net.momirealms.craftengine.core.plugin.dialog.internal.DialogSession;
import net.momirealms.craftengine.core.plugin.network.ConnectionState;
import net.momirealms.craftengine.core.plugin.network.NetWorkUser;
import net.momirealms.craftengine.core.plugin.network.event.NMSPacketEvent;
import net.momirealms.craftengine.core.plugin.network.listener.NMSPacketListener;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.common.ServerboundCustomClickActionPacketProxy;
import net.momirealms.sparrow.nbt.Tag;

public final class NMSCustomClickActionListener implements NMSPacketListener {
    public static final NMSPacketListener INSTANCE = new NMSCustomClickActionListener();

    private NMSCustomClickActionListener() {
    }

    @Override
    public void onPacketReceive(NetWorkUser user, NMSPacketEvent event, Object packet) {
        if (user.decoderState() != ConnectionState.PLAY) {
            return;
        }
        DialogSession session = ((BukkitServerPlayer) user).dialogSession();
        if (session == null) {
            return;
        }
        Key id = KeyUtils.identifierToKey(ServerboundCustomClickActionPacketProxy.INSTANCE.id(packet));
        if (!session.hasAction(id)) {
            return;
        }
        Object payload = ServerboundCustomClickActionPacketProxy.INSTANCE.payload(packet).orElse(null);
        Tag tag = payload == null ? null : RegistryOps.NBT.convertTo(RegistryOps.SPARROW_NBT, payload);
        if (session.handleClick(id, tag)) {
            event.setCancelled(true);
        }
    }
}
