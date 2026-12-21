package net.momirealms.craftengine.core.pack.bedrock.hud;

import net.momirealms.craftengine.bedrock.network.BedrockProtocol.BetterHudCapability;
import net.momirealms.craftengine.bedrock.text.BetterHudFrame;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.plugin.compatibility.BetterHudProvider;
import net.momirealms.craftengine.core.plugin.logger.PluginLogger;
import net.momirealms.craftengine.core.plugin.network.mod.protocol.ClientboundBetterHudPacket;
import org.jetbrains.annotations.Nullable;

public final class BetterHudSession {
    private static final int RETRY_TICKS = 100;
    private BetterHudProvider provider;
    private BetterHudCapability capability;
    private BetterHudProvider.Renderer renderer;
    private BetterHudFrame frame;
    private ClientboundBetterHudPacket last = ClientboundBetterHudPacket.CLEAR;
    private boolean failed;
    private int failedAt;

    @Nullable
    public ClientboundBetterHudPacket update(BetterHudProvider provider, BetterHudCapability capability, Player player, int tick, PluginLogger logger) {
        boolean renegotiated = this.capability != capability;
        if (this.provider != provider || renegotiated) {
            BetterHudPack pack = provider.pack();
            this.provider = provider;
            this.capability = capability;
            this.failed = false;
            if (!capability.matches(pack.prefix(), pack.mapping() != null)) {
                this.renderer = null;
                this.frame = null;
                return this.clear();
            }
            this.renderer = provider.newRenderer();
            if (this.renderer == null) {
                this.frame = null;
                this.last = new ClientboundBetterHudPacket(pack.prefix());
                return this.last;
            }
            this.frame = new BetterHudFrame(pack.prefix(), pack.slots().size());
            if (this.last != ClientboundBetterHudPacket.CLEAR && (renegotiated || !this.last.frame().startsWith(pack.prefix()))) {
                return this.clear();
            }
        } else if (this.frame == null || (this.failed && Integer.compareUnsigned(tick - this.failedAt, RETRY_TICKS) < 0)) {
            return null;
        } else {
            this.frame.clear();
        }
        try {
            this.renderer.render(player, this.frame);
            this.failed = false;
        } catch (Exception | LinkageError e) {
            if (!this.failed) {
                logger.warn("Failed to render BetterHud for " + player.uuid(), e);
            }
            this.failed = true;
            this.failedAt = tick;
            return this.clear();
        }
        if (this.frame.matches(this.last.frame())) {
            return null;
        }
        String content = this.frame.encode();
        this.last = content.isEmpty() ? ClientboundBetterHudPacket.CLEAR : new ClientboundBetterHudPacket(content);
        return this.last;
    }

    @Nullable
    public ClientboundBetterHudPacket clear() {
        if (this.last == ClientboundBetterHudPacket.CLEAR) {
            return null;
        }
        this.last = ClientboundBetterHudPacket.CLEAR;
        return this.last;
    }
}
