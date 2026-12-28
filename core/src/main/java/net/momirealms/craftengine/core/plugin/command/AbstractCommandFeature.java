package net.momirealms.craftengine.core.plugin.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.momirealms.craftengine.core.plugin.Plugin;
import net.momirealms.craftengine.core.util.AdventureHelper;

public abstract class AbstractCommandFeature implements CommandFeature {
    protected final CraftEngineCommandManager commandManager;
    private final Plugin plugin;
    protected CommandConfig commandConfig;

    public AbstractCommandFeature(CraftEngineCommandManager commandManager, Plugin plugin) {
        this.commandManager = commandManager;
        this.plugin = plugin;
    }

    public abstract Command.Builder assembleCommand(Command.Builder builder);

    @Override
    public Command createCommand(Command.Builder builder) {
        return this.assembleCommand(builder).build();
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
    public void handleFeedback(CommandContext context, TranslatableComponent key, Component... args) {
        if (context.flags().hasFlag(FlagKeys.SILENT)) {
            return;
        }
        this.commandManager.handleCommandFeedback(context.source(), key, args);
    }

    protected final void handleSuccess(CommandContext context, TranslatableComponent key, Component... args) {
        if (context.flags().hasFlag(FlagKeys.SILENT)) {
            return;
        }
        CommandSourceStack source = context.source();
        this.handleSuccess(source, key.key(), this.plugin.translationManager().render(key.arguments(args), source.locale()));
    }

    protected final void handleSuccess(CommandSourceStack source, String key, Component rendered) {
        this.commandManager.handleCommandFeedback(source, key, rendered);
        if (this.commandConfig.broadcastToAdmins() && !rendered.equals(Component.empty())) {
            source.broadcastToAdmins(AdventureHelper.stripStyles(rendered));
        }
    }

    protected final void handleFailure(CommandContext context, TranslatableComponent key, Component... args) {
        if (context.flags().hasFlag(FlagKeys.SILENT)) {
            context.fail();
            return;
        }
        context.fail(this.plugin.translationManager().render(key.arguments(args), context.source().locale()));
    }

    @Override
    public void handleFeedback(CommandSourceStack source, TranslatableComponent key, Component... args) {
        this.commandManager.handleCommandFeedback(source, key, args);
    }

    @Override
    public CraftEngineCommandManager commandManager() {
        return this.commandManager;
    }

    @Override
    public CommandConfig commandConfig() {
        return this.commandConfig;
    }

    public void setCommandConfig(CommandConfig commandConfig) {
        this.commandConfig = commandConfig;
    }

    @Override
    public Plugin plugin() {
        return this.plugin;
    }
}
