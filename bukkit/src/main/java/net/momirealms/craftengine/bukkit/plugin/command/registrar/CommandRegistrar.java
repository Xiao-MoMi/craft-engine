package net.momirealms.craftengine.bukkit.plugin.command.registrar;

import net.momirealms.craftengine.core.plugin.command.CommandTree;
import org.bukkit.command.CommandSender;

public interface CommandRegistrar {

    void register(CommandTree<CommandSender> tree);

    void unregister();
}
