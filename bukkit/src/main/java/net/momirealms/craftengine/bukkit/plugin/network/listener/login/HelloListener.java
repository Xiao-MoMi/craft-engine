package net.momirealms.craftengine.bukkit.plugin.network.listener.login;

import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.plugin.network.NetWorkUser;
import net.momirealms.craftengine.core.plugin.network.event.ByteBufPacketEvent;
import net.momirealms.craftengine.core.plugin.network.listener.ByteBufferPacketListener;
import net.momirealms.craftengine.core.util.FriendlyByteBuf;
import net.momirealms.craftengine.core.util.VersionHelper;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

public final class HelloListener implements ByteBufferPacketListener {
    public static final ByteBufferPacketListener INSTANCE = new HelloListener();

    private HelloListener() {}

    @Override
    public void onPacketReceive(NetWorkUser user, ByteBufPacketEvent event) {
        BukkitServerPlayer player = (BukkitServerPlayer) user;
        FriendlyByteBuf buf = event.getBuffer();
        String name = buf.readUtf(16);
        player.setUnverifiedName(name);
        if (player.uuid() != null) {
            return;
        }
        if (VersionHelper.isOrAbove1_20_2) {
            player.setUUID(buf.readUUID());
        } else {
            Optional<UUID> uuid = buf.readOptional(FriendlyByteBuf::readUUID);
            if (uuid.isPresent()) {
                player.setUUID(uuid.get());
            } else {
                player.setUUID(UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8)));
            }
        }
    }
}
