package net.momirealms.craftengine.core.plugin.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.momirealms.craftengine.core.plugin.Plugin;

public interface CommandFeature {

    Command createCommand(Command.Builder builder);

    String getFeatureID();

    void registerRelatedFunctions();

    void unregisterRelatedFunctions();

    void handleFeedback(CommandContext context, TranslatableComponent.Builder key, Component... args);

    void handleFeedback(CommandSourceStack source, TranslatableComponent.Builder key, Component... args);

    CraftEngineCommandManager commandManager();

    CommandConfig commandConfig();

    Plugin plugin();

    default boolean isAvailable() {
        return true;
    }
}
