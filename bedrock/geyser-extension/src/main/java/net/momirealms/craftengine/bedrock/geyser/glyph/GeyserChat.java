package net.momirealms.craftengine.bedrock.geyser.glyph;

import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayer;
import org.geysermc.geyser.translator.protocol.PacketTranslator;
import org.geysermc.mcprotocollib.network.packet.Packet;
import org.jetbrains.annotations.Nullable;

public final class GeyserChat {
    private final ThreadLocal<String> locale = new ThreadLocal<>();
    private final ThreadLocal<boolean[]> imageMatch = ThreadLocal.withInitial(() -> new boolean[1]);

    @Nullable
    String locale() {
        return this.locale.get();
    }

    boolean[] imageMatch() {
        return this.imageMatch.get();
    }

    public <T extends Packet> void translate(GeyserPlayer player, T packet, PacketTranslator<T> original) {
        String previous = this.locale.get();
        this.locale.set(player.clientPackLoaded() ? player.locale() : null);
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
