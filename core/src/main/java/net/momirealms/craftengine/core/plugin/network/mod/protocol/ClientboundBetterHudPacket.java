package net.momirealms.craftengine.core.plugin.network.mod.protocol;

import net.momirealms.craftengine.bedrock.network.BedrockProtocol;
import net.momirealms.craftengine.bedrock.text.BetterHudFrame;
import net.momirealms.craftengine.core.plugin.network.codec.NetworkCodec;
import net.momirealms.craftengine.core.plugin.network.mod.ClientCustomPacket;
import net.momirealms.craftengine.core.util.FriendlyByteBuf;
import net.momirealms.craftengine.core.util.Key;

import java.nio.charset.StandardCharsets;

public record ClientboundBetterHudPacket(String frame) implements ClientCustomPacket {
    public static final Key ID = Key.of(BedrockProtocol.BETTER_HUD_CHANNEL);
    public static final NetworkCodec<FriendlyByteBuf, ClientboundBetterHudPacket> CODEC = ClientCustomPacket.codec((packet, buffer) -> buffer.writeBytes(packet.encode()), buffer -> {
        String frame = BetterHudFrame.read(buffer.nioBuffer());
        buffer.skipBytes(buffer.readableBytes());
        return new ClientboundBetterHudPacket(frame);
    });
    public static final ClientboundBetterHudPacket CLEAR = new ClientboundBetterHudPacket("");

    @Override
    public byte[] encode() {
        return this.frame.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public Key id() {
        return ID;
    }

    @Override
    public NetworkCodec<FriendlyByteBuf, ClientboundBetterHudPacket> codec() {
        return CODEC;
    }
}
