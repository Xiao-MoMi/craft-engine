package net.momirealms.craftengine.core.plugin.network.mod.protocol;

import net.momirealms.craftengine.bedrock.network.BedrockProtocol;
import net.momirealms.craftengine.bedrock.network.BedrockProtocol.BetterHudCapability;
import net.momirealms.craftengine.bedrock.network.BedrockProtocol.HandshakeResponse;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.network.BedrockCreativeItemSender;
import net.momirealms.craftengine.core.plugin.network.NetWorkUser;
import net.momirealms.craftengine.core.plugin.network.codec.NetworkCodec;
import net.momirealms.craftengine.core.plugin.network.event.ByteBufPacketEvent;
import net.momirealms.craftengine.core.plugin.network.mod.ServerCustomPacket;
import net.momirealms.craftengine.core.util.FriendlyByteBuf;
import net.momirealms.craftengine.core.util.Key;

public record ServerboundBedrockHandshakePacket(HandshakeResponse response) implements ServerCustomPacket {
    public static final Key ID = Key.of(BedrockProtocol.HANDSHAKE_CHANNEL);
    public static final NetworkCodec<FriendlyByteBuf, ServerboundBedrockHandshakePacket> CODEC = ServerCustomPacket.codec((packet, buf) -> buf.writeBytes(packet.response.encode()), buf -> {
        HandshakeResponse response = HandshakeResponse.read(buf.nioBuffer());
        buf.skipBytes(buf.readableBytes());
        return new ServerboundBedrockHandshakePacket(response);
    });

    @Override
    public Key id() {
        return ID;
    }

    @Override
    public NetworkCodec<FriendlyByteBuf, ServerboundBedrockHandshakePacket> codec() {
        return CODEC;
    }

    @Override
    public void handle(NetWorkUser user, ByteBufPacketEvent event) {
        event.setCancelled(true);
        if (this.response.protocolVersion() != BedrockProtocol.VERSION) {
            return;
        }
        if (this.response.betterHud() != BetterHudCapability.LEGACY) {
            user.setBetterHudCapability(this.response.betterHud());
        }
        if (user.hasBedrockExtension()) {
            return;
        }
        user.setBedrockProtocol(this.response.protocolVersion());
        if (user instanceof Player player) {
            BedrockCreativeItemSender.send(player, this.response.javaProtocol());
        }
    }
}
