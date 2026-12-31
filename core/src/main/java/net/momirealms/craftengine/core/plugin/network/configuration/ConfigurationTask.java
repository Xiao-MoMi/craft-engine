package net.momirealms.craftengine.core.plugin.network.configuration;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.entity.player.Player;
import org.jetbrains.annotations.NotNull;

public interface ConfigurationTask {

    @NotNull
    Player player();

    boolean complete();

    boolean disconnect(@NotNull Component reason);
}
