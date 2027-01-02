package net.momirealms.craftengine.bukkit.api.event;

import org.bukkit.Bukkit;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * Fired before CraftEngine scans pack configurations. Reloads can run off the server thread.
 * Check {@link #isAsynchronous()} before accessing thread-confined APIs.
 */
public final class ResourceLoadEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();
    private final Consumer<Path> register;

    @ApiStatus.Internal
    public ResourceLoadEvent(Consumer<Path> register) {
        super(!Bukkit.isPrimaryThread());
        this.register = register;
    }

    /**
     * Adds a pack, group directory or ZIP for this scan only
     *
     * @param path directory to scan or ZIP with pack content at its root
     */
    public void addPack(Path path) {
        this.register.accept(path);
    }

    @NotNull
    public static HandlerList getHandlerList() {
        return HANDLERS;
    }

    @NotNull
    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }
}
