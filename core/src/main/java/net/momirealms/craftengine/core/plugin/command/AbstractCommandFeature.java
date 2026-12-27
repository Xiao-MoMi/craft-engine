package net.momirealms.craftengine.core.plugin.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.momirealms.craftengine.core.plugin.Plugin;

public abstract class AbstractCommandFeature<C> implements CommandFeature<C> {
    protected final CraftEngineCommandManager<C> commandManager;
    private final Plugin plugin;
    protected CommandConfig<C> commandConfig;

    public AbstractCommandFeature(CraftEngineCommandManager<C> commandManager, Plugin plugin) {
        this.commandManager = commandManager;
        this.plugin = plugin;
    }

    public abstract Command.Builder<? extends C> assembleCommand(Command.Builder<C> builder);

    @Override
    @SuppressWarnings("unchecked")
    public Command<C> createCommand(Command.Builder<C> builder) {
        return (Command<C>) assembleCommand(builder).build();
    }

    @Override
    public void registerRelatedFunctions() {
        // empty
    }

    @Override
    public void unregisterRelatedFunctions() {
        // empty
    }

    @Override
    @SuppressWarnings("unchecked")
    public void handleFeedback(CommandContext<?> context, TranslatableComponent.Builder key, Component... args) {
        if (context.flags().hasFlag(FlagKeys.SILENT)) {
            return;
        }
        commandManager.handleCommandFeedback((C) context.sender(), key, args);
    }

    @Override
    public void handleFeedback(C sender, TranslatableComponent.Builder key, Component... args) {
        commandManager.handleCommandFeedback(sender, key, args);
    }

    @Override
    public CraftEngineCommandManager<C> commandManager() {
        return commandManager;
    }

    @Override
    public CommandConfig<C> commandConfig() {
        return commandConfig;
    }

    public void setCommandConfig(CommandConfig<C> commandConfig) {
        this.commandConfig = commandConfig;
    }

    @Override
    public Plugin plugin() {
        return plugin;
    }
}
