package net.momirealms.craftengine.bedrock.geyser.network.protocol;

import net.momirealms.craftengine.bedrock.geyser.network.ClientCustomPacket;
import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayer;
import net.momirealms.craftengine.bedrock.geyser.title.BetterHudSession;
import net.momirealms.craftengine.bedrock.network.BedrockProtocol;
import net.momirealms.craftengine.bedrock.network.codec.PacketCodec;
import net.momirealms.craftengine.bedrock.text.BetterHudFrame;

import java.nio.ByteBuffer;

public record ClientboundBetterHudPacket(ByteBuffer data) implements ClientCustomPacket {
    public static final String ID = BedrockProtocol.BETTER_HUD_CHANNEL;
    public static final PacketCodec<ClientboundBetterHudPacket> CODEC = PacketCodec.of(packet -> {
        byte[] bytes = new byte[packet.data.remaining()];
        packet.data.duplicate().get(bytes);
        return bytes;
    }, ClientboundBetterHudPacket::new);

    @Override
    public String id() {
        return ID;
    }

    @Override
    public void handle(GeyserPlayer player) {
        BetterHudSession hud = player.betterHud();
        if (hud == null) {
            return;
        }
        String frame;
        try {
            frame = BetterHudFrame.read(this.data);
        } catch (IllegalArgumentException ignored) {
            return;
        }
        player.session().ensureInEventLoop(() -> {
            if (player.betterHud() == hud) {
                hud.update(frame);
            }
        });
    }
}
