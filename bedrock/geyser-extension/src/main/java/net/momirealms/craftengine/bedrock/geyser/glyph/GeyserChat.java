package net.momirealms.craftengine.bedrock.geyser.glyph;

import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayer;
import org.geysermc.geyser.translator.protocol.PacketTranslator;
import org.geysermc.mcprotocollib.network.packet.Packet;
import org.jetbrains.annotations.Nullable;

public final class GeyserChat {
    private final boolean images;
    private final ThreadLocal<String> locale = new ThreadLocal<>();
    private final ThreadLocal<boolean[]> layoutMatch = ThreadLocal.withInitial(() -> new boolean[1]);

    GeyserChat(boolean images) {
        this.images = images;
    }

    boolean images() {
        return this.images;
    }

    @Nullable
    String locale() {
        return this.locale.get();
    }

    boolean[] layoutMatch() {
        return this.layoutMatch.get();
    }

    public <T extends Packet> void translate(GeyserPlayer player, T packet, PacketTranslator<T> original) {
        String previous = this.locale.get();
        // null 表示非聊天文本。未加载资源包的聊天仍需移除原始间距码点。
        this.locale.set(player.clientPackLoaded() ? player.locale() : "");
        try {
            original.translate(player.session(), packet);
        } finally {
            if (previous == null) {
                this.locale.remove();
            } else {
                this.locale.set(previous);
            }
        }
    }
}
