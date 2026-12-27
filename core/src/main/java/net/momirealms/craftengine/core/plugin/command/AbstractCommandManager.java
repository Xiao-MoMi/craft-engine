package net.momirealms.craftengine.core.plugin.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.momirealms.craftengine.core.plugin.Plugin;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.locale.TranslationManager;
import net.momirealms.craftengine.core.util.TriConsumer;
import net.momirealms.craftengine.core.util.YamlUtils;
import net.momirealms.sparrow.yaml.YamlDocument;
import net.momirealms.sparrow.yaml.node.SectionNode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public abstract class AbstractCommandManager implements CraftEngineCommandManager {
    private static final Pattern SYNTAX_SYMBOLS = Pattern.compile("[^\\s\\w\\-]");
    protected final HashSet<CommandFeature> registeredFeatures = new HashSet<>();
    protected final CommandTree commandTree = new CommandTree();
    protected final Plugin plugin;
    private TriConsumer<CommandSourceStack, String, Component> feedbackConsumer;

    public AbstractCommandManager(Plugin plugin) {
        this.plugin = plugin;
        this.feedbackConsumer = this.defaultFeedbackConsumer();
    }

    @Override
    public void setFeedbackConsumer(@NotNull TriConsumer<CommandSourceStack, String, Component> feedbackConsumer) {
        this.feedbackConsumer = feedbackConsumer;
    }

    @Override
    public TriConsumer<CommandSourceStack, String, Component> defaultFeedbackConsumer() {
        return (source, node, component) -> source.sendMessage(component);
    }

    @Override
    public CommandConfig getCommandConfig(YamlDocument document, String featureID) {
        SectionNode section = YamlUtils.reader(document).getSection(featureID);
        if (section == null) {
            return null;
        }
        YamlUtils.Reader config = YamlUtils.reader(section);
        return new CommandConfig.Builder()
                .permission(config.getString("permission"))
                .usages(config.getStringList("usage"))
                .enable(config.getBoolean("enable", false))
                .build();
    }

    @Override
    public Collection<Command.Builder> buildCommandBuilders(CommandConfig config) {
        ArrayList<Command.Builder> list = new ArrayList<>();
        for (String usage : config.getUsages()) {
            String path = usage.trim();
            if (!path.startsWith("/") || path.substring(1).isBlank()) {
                throw new IllegalArgumentException("Invalid command usage '" + usage + "'");
            }
            String[] split = path.substring(1).trim().split("\\s+");
            Command.Builder builder = Command.builder(split[0]);
            for (int i = 1; i < split.length; i++) {
                builder.literal(split[i]);
            }
            list.add(builder.permission(config.getPermission()));
        }
        return list;
    }

    @Override
    public void registerFeature(CommandFeature feature, CommandConfig config) {
        if (!config.isEnable()) {
            throw new IllegalArgumentException("Registering a disabled command feature is not allowed");
        }
        try {
            for (Command.Builder builder : this.buildCommandBuilders(config)) {
                this.commandTree.insert(feature.createCommand(builder));
            }
        } catch (IllegalArgumentException | IllegalStateException e) {
            throw new IllegalArgumentException("Invalid commands.yml feature '" + feature.getFeatureID() + "' " + config.getUsages() + " - " + e.getMessage(), e);
        }
        feature.registerRelatedFunctions();
        this.registeredFeatures.add(feature);
        if (feature instanceof AbstractCommandFeature commandFeature) {
            commandFeature.setCommandConfig(config);
        }
    }

    @Override
    public void registerDefaultFeatures() {
        YamlDocument document = Config.instance().loadYamlConfig(commandsFile,
                Config.yamlUpgradeBuilder()
                    .updateComments(true)
                    .deleteRemovedNodes(true)
                    .build()
        );
        try {
            document.save(this.plugin.dataFolderPath().resolve("commands.yml"));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        this.features().values().forEach(feature -> {
            CommandConfig config = this.getCommandConfig(document, feature.getFeatureID());
            if (config != null && config.isEnable() && feature.isAvailable()) {
                this.registerFeature(feature, config);
            }
        });
    }

    @Override
    public void unregisterFeatures() {
        this.commandTree.clear();
        this.registeredFeatures.forEach(CommandFeature::unregisterRelatedFunctions);
        this.registeredFeatures.clear();
    }

    public boolean canAccess(CommandSourceStack source, CommandTree.Node node) {
        return this.canAccess(source::hasPermission, node);
    }

    public boolean canAccess(Predicate<String> permission, CommandTree.Node node) {
        for (Command command : node.commands()) {
            if (command.permission() == null || permission.test(command.permission())) {
                return true;
            }
        }
        return false;
    }

    boolean canUse(CommandSourceStack source, Command command) {
        return command.permission() == null || source.hasPermission(command.permission());
    }

    @Nullable
    Component execute(Command command, CommandContext context) {
        CommandSourceStack source = context.source();
        if (!this.canUse(source, command)) {
            return this.renderError(source, "exception.no_permission");
        }
        if (command.playerOnly() && source.player() == null) {
            return this.renderError(source, "exception.invalid_sender", Component.text(source.executorName(), NamedTextColor.GRAY), Component.text("Player", NamedTextColor.GRAY));
        }
        context.parseAll();
        command.handler().accept(context);
        return context.failure();
    }

    Component invalidArgument(CommandSourceStack source, CommandParseException exception) {
        Component error = exception.component();
        if (error instanceof TranslatableComponent message && message.key().equals("exception.invalid_syntax")) {
            return this.renderIfKnown(source, message);
        }
        return this.renderError(source, "exception.invalid_argument", this.renderIfKnown(source, error).colorIfAbsent(NamedTextColor.GRAY));
    }

    Component unexpectedError(CommandSourceStack source, Command command, Throwable cause) {
        this.plugin.logger().error("An error occurred while executing command: " + command.syntax(), cause);
        return this.renderError(source, "exception.unexpected");
    }

    void logSuggestionError(Command command, Throwable cause) {
        this.plugin.logger().error("An error occurred while suggesting arguments for command: " + command.syntax(), cause);
    }

    // Brigadier 无法匹配输入时调用，沿着字面量节点找到最接近的命令并给出对应提示
    public void handleSyntaxError(CommandSourceStack source, String input) {
        String[] tokens = input.trim().split("\\s+");
        CommandTree.Node node = this.commandTree.root(tokens[0].substring(tokens[0].indexOf(':') + 1));
        if (node == null) {
            this.sendError(source, "exception.no_such_command");
            return;
        }
        StringBuilder path = new StringBuilder(node.component().name());
        for (int i = 1; i < tokens.length && this.canAccess(source, node); i++) {
            CommandTree.Node child = node.child(tokens[i]);
            if (child == null || !child.component().isLiteral()) {
                break;
            }
            node = child;
            path.append(' ').append(node.component().name());
        }
        List<Command> usable = node.commands().stream().filter(command -> this.canUse(source, command)).toList();
        if (usable.isEmpty()) {
            this.sendError(source, "exception.no_permission");
            return;
        }
        String syntax;
        if (usable.size() == 1) {
            syntax = usable.getFirst().syntax();
        } else {
            String prefix = path.toString();
            syntax = prefix + " " + node.children().stream()
                    .filter(child -> this.canAccess(source, child))
                    .map(child -> child.component().isLiteral() ? child.component().name() : child.owner().syntax().substring(prefix.length() + 1))
                    .collect(Collectors.joining("|"));
        }
        Component highlighted = Component.text("/" + syntax, NamedTextColor.GRAY)
                .replaceText(builder -> builder.match(SYNTAX_SYMBOLS).replacement(match -> match.color(NamedTextColor.WHITE)));
        this.sendError(source, "exception.invalid_syntax", highlighted);
    }

    private void sendError(CommandSourceStack source, String key, Component... arguments) {
        this.handleCommandFeedback(source, key, this.renderError(source, key, arguments));
    }

    private Component renderError(CommandSourceStack source, String key, Component... arguments) {
        return Component.text().color(NamedTextColor.RED)
                .append(this.renderIfKnown(source, Component.translatable(key, arguments)))
                .build();
    }

    private Component renderIfKnown(CommandSourceStack source, Component component) {
        TranslationManager translationManager = this.plugin.translationManager();
        if (component instanceof TranslatableComponent translatable && translationManager.translationKeys().contains(translatable.key())) {
            return translationManager.render(translatable, source.locale());
        }
        return component;
    }

    @Override
    public void handleCommandFeedback(CommandSourceStack source, TranslatableComponent key, Component... args) {
        TranslatableComponent component = key.arguments(args);
        this.feedbackConsumer.accept(source, component.key(), this.plugin.translationManager().render(component, source.locale()));
    }

    @Override
    public void handleCommandFeedback(CommandSourceStack source, String node, Component component) {
        this.feedbackConsumer.accept(source, node, component);
    }
}
