package net.momirealms.craftengine.bukkit.api.event;

import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.plugin.network.configuration.ConfigurationTask;
import net.momirealms.craftengine.core.util.TriConsumer;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.time.Duration;
import java.util.function.Consumer;

public final class AsyncPlayerConfigurationEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();
    private final Player player;
    private final TriConsumer<Integer, Duration, Consumer<ConfigurationTask>> registration;

    @ApiStatus.Internal
    public AsyncPlayerConfigurationEvent(Player player, TriConsumer<Integer, Duration, Consumer<ConfigurationTask>> registration) {
        super(true);
        this.player = player;
        this.registration = registration;
    }

    @NotNull
    public Player player() {
        return this.player;
    }

    public void enqueue(@NotNull Duration timeout, @NotNull Consumer<ConfigurationTask> start) {
        this.enqueue(0, timeout, start);
    }

    public void enqueue(int priority, @NotNull Duration timeout, @NotNull Consumer<ConfigurationTask> start) {
        this.registration.accept(priority, timeout, start);
    }

    @NotNull
    public static HandlerList getHandlerList() {
        return HANDLERS;
    }

    @Override
    @NotNull
    public HandlerList getHandlers() {
        return HANDLERS;
    }
}
