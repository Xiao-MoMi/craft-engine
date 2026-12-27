package net.momirealms.craftengine.core.plugin.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.momirealms.craftengine.core.entity.player.Player;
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
import java.util.function.BiConsumer;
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
                .broadcastToAdmins(config.getBoolean("broadcast-to-admins"))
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
    public synchronized void registerFeature(CommandFeature feature, CommandConfig config) {
        this.registerBatch(List.of(new Registration(feature, config)));
    }

    private void stageFeature(CommandTree tree, CommandFeature feature, CommandConfig config) {
        if (!config.isEnable()) {
            throw new IllegalArgumentException("Registering a disabled command feature is not allowed");
        }
        if (feature.commandManager() != this) {
            throw new IllegalArgumentException("Command feature belongs to another command manager");
        }
        try {
            for (Command.Builder builder : this.buildCommandBuilders(config)) {
                tree.insert(feature.createCommand(builder));
            }
        } catch (IllegalArgumentException | IllegalStateException e) {
            throw new IllegalArgumentException("Invalid commands.yml feature '" + feature.getFeatureID() + "' " + config.getUsages() + " - " + e.getMessage(), e);
        }
    }

    private void registerBatch(List<Registration> registrations) {
        // 所有 usage 校验完毕再注册关联功能，最后一次性发布命令树。
        CommandTree staged = this.commandTree.copy();
        for (Registration registration : registrations) {
            this.stageFeature(staged, registration.feature(), registration.config());
        }
        int started = 0;
        try {
            for (Registration registration : registrations) {
                started++;
                registration.feature().registerRelatedFunctions();
            }
        } catch (RuntimeException | Error e) {
            while (started > 0) {
                try {
                    registrations.get(--started).feature().unregisterRelatedFunctions();
                } catch (RuntimeException | Error rollbackFailure) {
                    e.addSuppressed(rollbackFailure);
                }
            }
            throw e;
        }
        for (Registration registration : registrations) {
            this.registeredFeatures.add(registration.feature());
            if (registration.feature() instanceof AbstractCommandFeature commandFeature) {
                commandFeature.setCommandConfig(registration.config());
            }
        }
        this.commandTree.publish(staged);
    }

    @Override
    public synchronized void registerDefaultFeatures() {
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
        List<Registration> registrations = new ArrayList<>();
        for (CommandFeature feature : this.features().values()) {
            CommandConfig config = this.getCommandConfig(document, feature.getFeatureID());
            if (config != null && config.isEnable() && feature.isAvailable()) {
                registrations.add(new Registration(feature, config));
            }
        }
        this.registerBatch(registrations);
    }

    @Override
    public synchronized void unregisterFeatures() {
        this.commandTree.reset();
        this.registeredFeatures.forEach(CommandFeature::unregisterRelatedFunctions);
        this.registeredFeatures.clear();
    }

    public boolean canAccess(CommandSourceStack source, CommandTree.Node node) {
        return this.canAccess(source::hasPermission, node);
    }

    public boolean canAccess(Predicate<String> permission, CommandTree.Node node) {
        return node.canAccess(permission, true);
    }

    public boolean canSuggest(CommandSourceStack source, CommandTree.Node node) {
        return node.canAccess(source::hasPermission, !node.hasPlayerOnly() || source.player() != null);
    }

    boolean canUse(CommandSourceStack source, Command command) {
        return command.permission() == null || source.hasPermission(command.permission());
    }

    protected boolean ownsPlayer(Player player) {
        return true;
    }

    @Nullable
    CommandContext.Failure execute(Command command, CommandContext context) {
        CommandSourceStack source = context.source();
        if (!this.canUse(source, command)) {
            return new CommandContext.Failure(this.renderError(source, "exception.no_permission"));
        }
        Player player = command.playerOnly() ? source.player() : null;
        if (command.playerOnly() && player == null) {
            return new CommandContext.Failure(this.invalidSender(source));
        }
        context.parseAll();
        if (player != null && !this.ownsPlayer(player)) {
            context.fail(this.renderError(source, "command.region.unavailable"));
            return context.failure();
        }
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
        this.handleSyntaxError(source, input, (key, message) -> this.handleCommandFeedback(source, key, message));
    }

    public void handleSyntaxError(CommandSourceStack source, String input, BiConsumer<String, Component> feedback) {
        String[] tokens = input.trim().split("\\s+");
        CommandTree.Node node = this.commandTree.root(tokens[0].substring(tokens[0].indexOf(':') + 1));
        if (node == null) {
            feedback.accept("exception.no_such_command", this.renderError(source, "exception.no_such_command"));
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
        boolean player = node.hasPlayerOnly() && source.player() != null;
        List<Command> usable = node.commands().stream().filter(command -> (!command.playerOnly() || player) && this.canUse(source, command)).toList();
        if (usable.isEmpty()) {
            if (this.canAccess(source, node)) {
                feedback.accept("exception.invalid_sender", this.invalidSender(source));
            } else {
                feedback.accept("exception.no_permission", this.renderError(source, "exception.no_permission"));
            }
            return;
        }
        String syntax;
        if (usable.size() == 1) {
            syntax = usable.getFirst().syntax();
        } else {
            String prefix = path.toString();
            syntax = prefix + " " + node.children().stream()
                    .filter(child -> this.canSuggest(source, child))
                    .map(child -> child.component().isLiteral() ? child.component().name() : child.owner().syntax().substring(prefix.length() + 1))
                    .collect(Collectors.joining("|"));
        }
        Component highlighted = Component.text("/" + syntax, NamedTextColor.GRAY)
                .replaceText(builder -> builder.match(SYNTAX_SYMBOLS).replacement(match -> match.color(NamedTextColor.WHITE)));
        feedback.accept("exception.invalid_syntax", this.renderError(source, "exception.invalid_syntax", highlighted));
    }

    private Component invalidSender(CommandSourceStack source) {
        return this.renderError(source, "exception.invalid_sender", Component.text(source.executorName(), NamedTextColor.GRAY), Component.text("Player", NamedTextColor.GRAY));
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

    private record Registration(CommandFeature feature, CommandConfig config) {
    }
}
