package net.momirealms.craftengine.core.plugin.compatibility;

import net.momirealms.craftengine.bedrock.text.BetterHudFrame;
import net.momirealms.craftengine.core.pack.bedrock.hud.BetterHudPack;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

@FunctionalInterface
public interface BetterHudProvider {

    BetterHudPack pack();

    @Nullable
    default Renderer newRenderer() {
        return null;
    }

    @FunctionalInterface
    interface Renderer {
        void render(UUID playerId, BetterHudFrame frame);
    }
}
