package net.momirealms.craftengine.bedrock.network;

import net.momirealms.craftengine.bedrock.text.BetterHudFrame;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

public final class BedrockProtocol {
    public static final int VERSION = 8;
    public static final String HANDSHAKE_CHANNEL = "craftengine:bedrock_handshake";
    public static final String CREATIVE_ITEMS_CHANNEL = "craftengine:bedrock_creative_items";
    public static final String BETTER_HUD_CHANNEL = "craftengine:better_hud";
    public static final int CREATIVE_ITEMS_CHUNK_BYTES = 512 * 1024;

    private BedrockProtocol() {
    }

    public static byte[] handshake(int protocolVersion) {
        return ByteBuffer.allocate(Integer.BYTES).putInt(protocolVersion).array();
    }

    public static int readHandshake(ByteBuffer data) {
        return data.remaining() == Integer.BYTES ? data.getInt() : -1;
    }

    public record HandshakeResponse(int protocolVersion, int javaProtocol, BetterHudCapability betterHud) {
        private static final int HEADER_BYTES = 2 * Integer.BYTES + 1;
        private static final HandshakeResponse INVALID = new HandshakeResponse(-1, -1, BetterHudCapability.UNAVAILABLE);

        public byte[] encode() {
            ByteBuffer data = ByteBuffer.allocate(HEADER_BYTES + this.betterHud.prefix.length());
            data.putInt(this.protocolVersion).putInt(this.javaProtocol).put((byte) this.betterHud.mode);
            if (this.betterHud != BetterHudCapability.UNAVAILABLE) {
                data.put(this.betterHud.prefix.getBytes(StandardCharsets.US_ASCII));
            }
            return data.array();
        }

        public static HandshakeResponse read(ByteBuffer data) {
            if (data.remaining() < HEADER_BYTES) {
                return INVALID;
            }
            int version = data.getInt();
            int javaProtocol = data.getInt();
            int mode = data.get();
            if (mode == 0 && !data.hasRemaining()) {
                return new HandshakeResponse(version, javaProtocol, BetterHudCapability.UNAVAILABLE);
            }
            if ((mode != BetterHudCapability.DIRECT && mode != BetterHudCapability.RENDERED) || data.remaining() != BetterHudFrame.PREFIX_BYTES) {
                return INVALID;
            }
            String prefix = StandardCharsets.US_ASCII.decode(data).toString();
            if (!BetterHudFrame.validPrefix(prefix)) {
                return INVALID;
            }
            return new HandshakeResponse(version, javaProtocol, new BetterHudCapability(mode, prefix));
        }
    }

    public record BetterHudCapability(int mode, String prefix) {
        private static final int DIRECT = 1;
        private static final int RENDERED = 2;
        public static final BetterHudCapability UNAVAILABLE = new BetterHudCapability(0, "");

        public static BetterHudCapability of(String prefix, boolean rendered) {
            return new BetterHudCapability(rendered ? RENDERED : DIRECT, prefix);
        }

        public boolean matches(String prefix, boolean rendered) {
            return this.mode == (rendered ? RENDERED : DIRECT) && this.prefix.equals(prefix);
        }
    }
}
