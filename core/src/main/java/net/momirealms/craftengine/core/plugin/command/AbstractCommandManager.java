package net.momirealms.craftengine.core.plugin.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.momirealms.craftengine.core.plugin.Plugin;
import net.momirealms.craftengine.core.plugin.command.sender.Sender;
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
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public abstract class AbstractCommandManager<C> implements CraftEngineCommandManager<C> {
    private static final Pattern SYNTAX_SYMBOLS = Pattern.compile("[^\\s\\w\\-]");
    protected final HashSet<CommandFeature<C>> registeredFeatures = new HashSet<>();
    protected final CommandTree<C> commandTree = new CommandTree<>();
    protected final Plugin plugin;
    private TriConsumer<C, String, Component> feedbackConsumer;

    public AbstractCommandManager(Plugin plugin) {
        this.plugin = plugin;
        this.feedbackConsumer = defaultFeedbackConsumer();
    }

    @Override
    public void setFeedbackConsumer(@NotNull TriConsumer<C, String, Component> feedbackConsumer) {
        this.feedbackConsumer = feedbackConsumer;
    }

    @Override
    public TriConsumer<C, String, Component> defaultFeedbackConsumer() {
        return ((sender, node, component) -> {
            wrapSender(sender).sendMessage(
                component, true
            );
        });
    }

    protected abstract Sender wrapSender(C c);

    protected abstract boolean hasPermission(C sender, String permission);

    protected abstract void registerPlatformCommands();

    protected abstract void unregisterPlatformCommands();

    @Override
    public CommandConfig<C> getCommandConfig(YamlDocument document, String featureID) {
        SectionNode section = YamlUtils.reader(document).getSection(featureID);
        if (section == null) return null;
        YamlUtils.Reader config = YamlUtils.reader(section);
        return new CommandConfig.Builder<C>()
                .permission(config.getString("permission"))
                .usages(config.getStringList("usage"))
                .enable(config.getBoolean("enable", false))
                .build();
    }

    @Override
    public Collection<Command.Builder<C>> buildCommandBuilders(CommandConfig<C> config) {
        ArrayList<Command.Builder<C>> list = new ArrayList<>();
        for (String usage : config.getUsages()) {
            if (!usage.startsWith("/")) continue;
            String[] split = usage.substring(1).trim().split(" ");
            Command.Builder<C> builder = Command.builder(split[0]);
            for (int i = 1; i < split.length; i++) {
                builder.literal(split[i]);
            }
            list.add(builder.permission(config.getPermission()));
        }
        return list;
    }

    @Override
    public void registerFeature(CommandFeature<C> feature, CommandConfig<C> config) {
        if (!config.isEnable()) throw new RuntimeException("Registering a disabled command feature is not allowed");
        for (Command.Builder<C> builder : buildCommandBuilders(config)) {
            this.commandTree.insert(feature.createCommand(builder));
        }
        feature.registerRelatedFunctions();
        this.registeredFeatures.add(feature);
        ((AbstractCommandFeature<C>) feature).setCommandConfig(config);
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
            CommandConfig<C> config = getCommandConfig(document, feature.getFeatureID());
            if (config != null && config.isEnable() && feature.isAvailable()) {
                registerFeature(feature, config);
            }
        });
        this.registerPlatformCommands();
    }

    @Override
    public void unregisterFeatures() {
        this.unregisterPlatformCommands();
        this.commandTree.clear();
        this.registeredFeatures.forEach(CommandFeature::unregisterRelatedFunctions);
        this.registeredFeatures.clear();
    }

    public boolean canAccess(C sender, CommandTree.Node<C> node) {
        for (Command<C> command : node.commands()) {
            if (this.canUse(sender, command)) {
                return true;
            }
        }
        return false;
    }

    private boolean canUse(C sender, Command<C> command) {
        return command.permission() == null || this.hasPermission(sender, command.permission());
    }

    void execute(Command<C> command, CommandContext<C> context) {
        C sender = context.sender();
        if (!command.senderType().isInstance(sender)) {
            this.sendError(sender, "exception.invalid_sender",
                    Component.text(sender.getClass().getSimpleName(), NamedTextColor.GRAY), Component.text(command.senderType().getSimpleName(), NamedTextColor.GRAY));
            return;
        }
        if (!this.canUse(sender, command)) {
            this.sendError(sender, "exception.no_permission");
            return;
        }
        try {
            context.parseAll();
        } catch (CommandParseException e) {
            this.sendError(sender, "exception.invalid_argument", this.renderIfKnown(sender, e.component()).colorIfAbsent(NamedTextColor.GRAY));
            return;
        }
        try {
            command.handler().accept(context);
        } catch (Throwable t) {
            this.plugin.logger().error("An error occurred while executing command: " + command.syntax(), t);
            this.sendUnexpectedError(sender, t);
        }
    }

    // Brigadier 无法匹配输入时调用，沿着字面量节点找到最接近的命令并给出对应提示
    public void handleSyntaxError(C sender, String input) {
        String[] tokens = input.trim().split(" ");
        CommandTree.Node<C> node = this.commandTree.root(tokens[0].substring(tokens[0].indexOf(':') + 1));
        if (node == null) {
            this.sendError(sender, "exception.no_such_command");
            return;
        }
        StringBuilder path = new StringBuilder(node.component().name());
        for (int i = 1; i < tokens.length && this.canAccess(sender, node); i++) {
            CommandTree.Node<C> child = node.child(tokens[i]);
            if (child == null || !child.component().isLiteral()) {
                break;
            }
            node = child;
            path.append(' ').append(node.component().name());
        }
        List<Command<C>> usable = node.commands().stream().filter(command -> this.canUse(sender, command)).toList();
        if (usable.isEmpty()) {
            this.sendError(sender, "exception.no_permission");
            return;
        }
        String syntax;
        if (usable.size() == 1) {
            syntax = usable.getFirst().syntax();
        } else {
            syntax = path.append(' ').append(node.children().stream()
                    .filter(child -> child.component().isLiteral() && this.canAccess(sender, child))
                    .map(child -> child.component().name())
                    .collect(Collectors.joining("|"))).toString();
        }
        Component highlighted = Component.text("/" + syntax, NamedTextColor.GRAY)
                .replaceText(builder -> builder.match(SYNTAX_SYMBOLS).replacement(match -> match.color(NamedTextColor.WHITE)));
        this.sendError(sender, "exception.invalid_syntax", highlighted);
    }

    private void sendUnexpectedError(C sender, Throwable throwable) {
        StringWriter writer = new StringWriter();
        throwable.printStackTrace(new PrintWriter(writer));
        String stackTrace = writer.toString().replace("\t", "    ");
        Component hover = Component.text(String.valueOf(throwable.getMessage()))
                .appendNewline()
                .append(Component.text(stackTrace))
                .appendNewline()
                .append(Component.text("    Click to copy", NamedTextColor.GRAY, TextDecoration.ITALIC));
        String key = "exception.unexpected";
        this.handleCommandFeedback(sender, key, this.renderError(sender, key)
                .hoverEvent(HoverEvent.showText(hover))
                .clickEvent(ClickEvent.copyToClipboard(stackTrace)));
    }

    private void sendError(C sender, String key, Component... arguments) {
        this.handleCommandFeedback(sender, key, this.renderError(sender, key, arguments));
    }

    private Component renderError(C sender, String key, Component... arguments) {
        return Component.text().color(NamedTextColor.RED)
                .append(this.renderIfKnown(sender, Component.translatable(key, arguments)))
                .build();
    }

    private Component renderIfKnown(C sender, Component component) {
        TranslationManager translationManager = this.plugin.translationManager();
        if (component instanceof TranslatableComponent translatable && translationManager.translationKeys().contains(translatable.key())) {
            return translationManager.render(translatable, getLocale(sender));
        }
        return component;
    }

    @Override
    public void handleCommandFeedback(C sender, TranslatableComponent.Builder key, Component... args) {
        TranslatableComponent component = key.arguments(args).build();
        this.feedbackConsumer.accept(sender, component.key(), this.plugin.translationManager().render(component, getLocale(sender)));
    }

    @Override
    public void handleCommandFeedback(C sender, String node, Component component) {
        this.feedbackConsumer.accept(sender, node, component);
    }

    protected abstract Locale getLocale(C sender);
}
