package net.momirealms.craftengine.core.plugin.command;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.entity.Entity;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.world.WorldPosition;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

public interface CommandSourceStack {

    Object minecraftSource();

    @Nullable
    Entity entity();

    @Nullable
    Player player();

    default Player requirePlayer() {
        Player player = this.player();
        if (player == null) {
            throw new IllegalStateException("This command requires a player executor");
        }
        return player;
    }

    String executorName();

    WorldPosition position();

    WorldPosition anchoredPosition();

    boolean isPlayerSource();

    boolean hasPermission(String permission);

    @Nullable
    Locale locale();

    void sendMessage(Component message);

    default void broadcastToAdmins(Component message) {
    }

    default void sendMessage(String message) {
        this.sendMessage(Component.text(message));
    }
}
