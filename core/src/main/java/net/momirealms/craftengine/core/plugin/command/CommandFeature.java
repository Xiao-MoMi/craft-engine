package net.momirealms.craftengine.core.plugin.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.momirealms.craftengine.core.plugin.Plugin;

public interface CommandFeature<C> {

    Command<C> createCommand(Command.Builder<C> builder);

    String getFeatureID();

    void registerRelatedFunctions();

    void unregisterRelatedFunctions();

    void handleFeedback(CommandContext<?> context, TranslatableComponent.Builder key, Component... args);

    void handleFeedback(C sender, TranslatableComponent.Builder key, Component... args);

    CraftEngineCommandManager<C> commandManager();

    CommandConfig<C> commandConfig();

    Plugin plugin();

    default boolean isAvailable() {
        return true;
    }
}
