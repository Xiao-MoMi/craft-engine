package net.momirealms.craftengine.bukkit.plugin.command.debug;

import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;

public final class TestCommand extends BukkitCommandFeature {

    public TestCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .handler(context -> {
                    // DO NOT PUSH ANY CODE FOR TEST COMMAND
                    // 禁止推送含有实现的Test指令
                });
    }

    @Override
    public String getFeatureID() {
        return "debug_test";
    }
}
