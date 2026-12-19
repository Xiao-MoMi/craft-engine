package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import kr.toxicity.hud.api.player.HudPlayer;
import net.momirealms.craftengine.bedrock.text.BetterHudFrame;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.plugin.logger.PluginLogger;

@FunctionalInterface
public interface BetterHudRenderEntry {
    void render(Player viewer, HudPlayer player, long tick, BetterHudFrame frame, PluginLogger logger);

    interface Definition {
        BetterHudRenderEntry create(BetterHudRenderSession session);

        BetterHudDiagnostic diagnostic();
    }
}
