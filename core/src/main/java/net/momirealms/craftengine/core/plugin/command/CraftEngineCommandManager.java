package net.momirealms.craftengine.core.plugin.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.util.Index;
import net.momirealms.craftengine.core.util.TriConsumer;
import net.momirealms.sparrow.yaml.YamlDocument;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;

public interface CraftEngineCommandManager {
    String commandsFile = "commands.yml";

    void unregisterFeatures();

    void registerFeature(CommandFeature feature, CommandConfig config);

    void registerDefaultFeatures();

    Index<String, CommandFeature> features();

    void setFeedbackConsumer(@NotNull TriConsumer<CommandSourceStack, String, Component> feedbackConsumer);

    TriConsumer<CommandSourceStack, String, Component> defaultFeedbackConsumer();

    CommandConfig getCommandConfig(YamlDocument document, String featureID);

    Collection<Command.Builder> buildCommandBuilders(CommandConfig config);

    void handleCommandFeedback(CommandSourceStack source, TranslatableComponent.Builder key, Component... args);

    void handleCommandFeedback(CommandSourceStack source, String node, Component component);
}
