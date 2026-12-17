package net.momirealms.craftengine.bedrock.geyser.network.protocol;

import net.momirealms.craftengine.bedrock.geyser.network.ServerCustomPacket;
import net.momirealms.craftengine.bedrock.network.BedrockProtocol;
import net.momirealms.craftengine.bedrock.network.BedrockProtocol.BetterHudCapability;
import net.momirealms.craftengine.bedrock.network.BedrockProtocol.HandshakeResponse;
import net.momirealms.craftengine.bedrock.network.codec.PacketCodec;
import org.geysermc.geyser.network.bedrock.GameProtocol;

public record ServerboundBedrockHandshakePacket(HandshakeResponse response) implements ServerCustomPacket {
    public static final String ID = BedrockProtocol.HANDSHAKE_CHANNEL;
    public static final ServerboundBedrockHandshakePacket WITHOUT_CREATIVE_ITEMS = new ServerboundBedrockHandshakePacket(BedrockProtocol.VERSION, -1);
    public static final ServerboundBedrockHandshakePacket WITH_CREATIVE_ITEMS = new ServerboundBedrockHandshakePacket(BedrockProtocol.VERSION, GameProtocol.getJavaProtocolVersion());
    public static final PacketCodec<ServerboundBedrockHandshakePacket> CODEC = PacketCodec.of(packet -> packet.response.encode(), buffer -> new ServerboundBedrockHandshakePacket(HandshakeResponse.read(buffer)));

    public ServerboundBedrockHandshakePacket(int protocolVersion, int javaProtocol) {
        this(new HandshakeResponse(protocolVersion, javaProtocol, BetterHudCapability.UNAVAILABLE));
    }

    public ServerboundBedrockHandshakePacket withBetterHud(BetterHudCapability capability) {
        if (this.response.betterHud() == capability) {
            return this;
        }
        return new ServerboundBedrockHandshakePacket(new HandshakeResponse(this.response.protocolVersion(), this.response.javaProtocol(), capability));
    }

    @Override
    public String id() {
        return ID;
    }
}
