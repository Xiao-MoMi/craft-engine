package net.momirealms.craftengine.core.plugin.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.momirealms.craftengine.core.plugin.Plugin;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.locale.TranslationManager;
import net.momirealms.craftengine.core.util.TriConsumer;
import net.momirealms.craftengine.core.util.YamlUtils;
import net.momirealms.sparrow.yaml.YamlDocument;
import net.momirealms.sparrow.yaml.node.SectionNode;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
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
            if (!usage.startsWith("/")) {
                continue;
            }
            String[] split = usage.substring(1).trim().split(" ");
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
        for (Command.Builder builder : this.buildCommandBuilders(config)) {
            this.commandTree.insert(feature.createCommand(builder));
        }
        feature.registerRelatedFunctions();
        this.registeredFeatures.add(feature);
        ((AbstractCommandFeature) feature).setCommandConfig(config);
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
        for (Command command : node.commands()) {
            if (this.canUse(source, command)) {
                return true;
            }
        }
        return false;
    }

    private boolean canUse(CommandSourceStack source, Command command) {
        return command.permission() == null || source.hasPermission(command.permission());
    }

    void execute(Command command, CommandContext context) {
        CommandSourceStack source = context.source();
        if (command.playerOnly() && source.player() == null) {
            this.sendError(source, "exception.invalid_sender", Component.text(source.executorName(), NamedTextColor.GRAY), Component.text("Player", NamedTextColor.GRAY));
            return;
        }
        if (!this.canUse(source, command)) {
            this.sendError(source, "exception.no_permission");
            return;
        }
        try {
            context.parseAll();
        } catch (CommandParseException e) {
            this.sendError(source, "exception.invalid_argument", this.renderIfKnown(source, e.component()).colorIfAbsent(NamedTextColor.GRAY));
            return;
        }
        try {
            command.handler().accept(context);
        } catch (Throwable t) {
            this.plugin.logger().error("An error occurred while executing command: " + command.syntax(), t);
            this.sendUnexpectedError(source, t);
        }
    }

    // Brigadier 无法匹配输入时调用，沿着字面量节点找到最接近的命令并给出对应提示
    public void handleSyntaxError(CommandSourceStack source, String input) {
        String[] tokens = input.trim().split(" ");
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
            syntax = path.append(' ').append(node.children().stream()
                    .filter(child -> child.component().isLiteral() && this.canAccess(source, child))
                    .map(child -> child.component().name())
                    .collect(Collectors.joining("|"))).toString();
        }
        Component highlighted = Component.text("/" + syntax, NamedTextColor.GRAY)
                .replaceText(builder -> builder.match(SYNTAX_SYMBOLS).replacement(match -> match.color(NamedTextColor.WHITE)));
        this.sendError(source, "exception.invalid_syntax", highlighted);
    }

    private void sendUnexpectedError(CommandSourceStack source, Throwable throwable) {
        StringWriter writer = new StringWriter();
        throwable.printStackTrace(new PrintWriter(writer));
        String stackTrace = writer.toString().replace("\t", "    ");
        Component hover = Component.text(String.valueOf(throwable.getMessage()))
                .appendNewline()
                .append(Component.text(stackTrace))
                .appendNewline()
                .append(Component.text("    Click to copy", NamedTextColor.GRAY, TextDecoration.ITALIC));
        String key = "exception.unexpected";
        this.handleCommandFeedback(source, key, this.renderError(source, key)
                .hoverEvent(HoverEvent.showText(hover))
                .clickEvent(ClickEvent.copyToClipboard(stackTrace)));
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
    public void handleCommandFeedback(CommandSourceStack source, TranslatableComponent.Builder key, Component... args) {
        TranslatableComponent component = key.arguments(args).build();
        this.feedbackConsumer.accept(source, component.key(), this.plugin.translationManager().render(component, source.locale()));
    }

    @Override
    public void handleCommandFeedback(CommandSourceStack source, String node, Component component) {
        this.feedbackConsumer.accept(source, node, component);
    }
}
