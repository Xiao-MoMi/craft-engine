package net.momirealms.craftengine.bukkit.plugin.command.registrar;

import org.bukkit.plugin.java.JavaPlugin;

public interface CommandRegistrar {

    void register();

    default void enable(JavaPlugin plugin) {
    }

    void unregister();
}
