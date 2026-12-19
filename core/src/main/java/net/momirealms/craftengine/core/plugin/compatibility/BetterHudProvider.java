package net.momirealms.craftengine.core.plugin.compatibility;

import net.momirealms.craftengine.bedrock.text.BetterHudFrame;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.pack.bedrock.hud.BetterHudPack;
import org.jetbrains.annotations.Nullable;

@FunctionalInterface
public interface BetterHudProvider {

    BetterHudPack pack();

    @Nullable
    default Renderer newRenderer() {
        return null;
    }

    @FunctionalInterface
    interface Renderer {
        void render(Player player, BetterHudFrame frame);
    }
}
