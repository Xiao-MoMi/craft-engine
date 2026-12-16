package net.momirealms.craftengine.bedrock.network;

import net.momirealms.craftengine.bedrock.text.BetterHudFrame;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

public final class BedrockProtocol {
    public static final int VERSION = 7;
    public static final String HANDSHAKE_CHANNEL = "craftengine:bedrock_handshake";
    public static final String CREATIVE_ITEMS_CHANNEL = "craftengine:bedrock_creative_items";
    public static final String BETTER_HUD_CHANNEL = "craftengine:better_hud";
    public static final int CREATIVE_ITEMS_CHUNK_BYTES = 512 * 1024;

    private BedrockProtocol() {
    }

    public static byte[] handshake(int protocolVersion) {
        return ByteBuffer.allocate(Integer.BYTES).putInt(protocolVersion).array();
    }

    public static byte[] handshake(int protocolVersion, int javaProtocol) {
        return ByteBuffer.allocate(2 * Integer.BYTES).putInt(protocolVersion).putInt(javaProtocol).array();
    }

    public static int readHandshake(ByteBuffer data) {
        return data.remaining() == Integer.BYTES ? data.getInt() : -1;
    }

    public record HandshakeResponse(int protocolVersion, int javaProtocol, BetterHudCapability betterHud) {
        private static final int LEGACY_BYTES = 2 * Integer.BYTES;
        private static final HandshakeResponse INVALID = new HandshakeResponse(-1, -1, BetterHudCapability.UNAVAILABLE);

        public byte[] encode() {
            if (this.betterHud == BetterHudCapability.LEGACY) {
                return handshake(this.protocolVersion, this.javaProtocol);
            }
            ByteBuffer data = ByteBuffer.allocate(LEGACY_BYTES + 1 + this.betterHud.prefix.length());
            data.putInt(this.protocolVersion).putInt(this.javaProtocol).put((byte) this.betterHud.mode);
            if (this.betterHud != BetterHudCapability.UNAVAILABLE) {
                data.put(this.betterHud.prefix.getBytes(StandardCharsets.US_ASCII));
            }
            return data.array();
        }

        public static HandshakeResponse read(ByteBuffer data) {
            if (data.remaining() < LEGACY_BYTES) {
                return INVALID;
            }
            int version = data.getInt();
            int javaProtocol = data.getInt();
            if (!data.hasRemaining()) {
                return new HandshakeResponse(version, javaProtocol, BetterHudCapability.LEGACY);
            }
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
        public static final BetterHudCapability LEGACY = new BetterHudCapability(-1, "");
        public static final BetterHudCapability UNAVAILABLE = new BetterHudCapability(0, "");

        public static BetterHudCapability of(String prefix, boolean rendered) {
            return new BetterHudCapability(rendered ? RENDERED : DIRECT, prefix);
        }

        public boolean matches(String prefix, boolean rendered) {
            return this == LEGACY || this.mode == (rendered ? RENDERED : DIRECT) && this.prefix.equals(prefix);
        }
    }
}
