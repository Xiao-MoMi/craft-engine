package net.momirealms.craftengine.bukkit.plugin.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.momirealms.craftengine.core.pack.PackDiagnostic;
import net.momirealms.craftengine.core.pack.PackEntry;
import net.momirealms.craftengine.core.pack.PackRegistry;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.*;
import net.momirealms.craftengine.core.plugin.command.parser.StringParser;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public abstract class ResourceCommand extends BukkitCommandFeature {
    protected ResourceCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    protected final Command.Builder toggle(Command.Builder builder, boolean enable) {
        return builder
                .flag(FlagKeys.SILENT_FLAG)
                .required("pack", StringParser.GREEDY_FLAG_YIELDING, (context, input) -> this.plugin().packManager().registry().entries().stream()
                        .filter(entry -> entry.editable() && entry.pack() != null && entry.pack().configuredEnabled() != enable)
                        .map(entry -> Suggestion.suggestion(entry.id()))
                        .toList())
                .handler(this.resourceChange(context -> this.setEnabled(context, enable)));
    }

    private void setEnabled(CommandContext context, boolean enable) {
        String id = context.get("pack");
        PackRegistry registry = this.plugin().packManager().registry();
        PackEntry entry = registry.entry(id);
        if (entry == null) {
            this.handleFailure(context, MessageConstants.COMMAND_RESOURCE_UNKNOWN, Component.text(id));
            return;
        }
        if (!entry.editable()) {
            this.handleFailure(context, MessageConstants.COMMAND_RESOURCE_READ_ONLY, Component.text(id), this.path(entry.path()));
            return;
        }
        try {
            if (!this.plugin().packManager().setPackEnabled(id, enable)) {
                this.handleFailure(context, MessageConstants.COMMAND_RESOURCE_CHANGED, Component.text(id));
                return;
            }
        } catch (IOException e) {
            this.plugin().logger().warn("Could not update pack.yml for resource " + id, e);
            this.handleFailure(context, MessageConstants.COMMAND_RESOURCE_WRITE_FAILED, Component.text(id), this.path(entry.path()));
            return;
        }
        if (!enable) {
            List<String> affected = registry.affectedBy(id);
            if (!affected.isEmpty()) {
                this.handleFeedback(context, MessageConstants.COMMAND_RESOURCE_IMPACT, Component.text(affected.size()), this.links(context.source(), affected));
            }
        }
        this.handleSuccess(context, enable ? MessageConstants.COMMAND_RESOURCE_ENABLE_SUCCESS : MessageConstants.COMMAND_RESOURCE_DISABLE_SUCCESS, Component.text(id));
    }

    protected final Command.Builder packArgument(Command.Builder builder) {
        return builder.required("pack", StringParser.GREEDY, (context, input) -> this.plugin().packManager().loadedPacks().stream()
                .map(pack -> Suggestion.suggestion(pack.id()))
                .toList());
    }

    protected final Component path(Path path) {
        Path absolute = path.toAbsolutePath().normalize();
        Path data = this.plugin().dataFolderPath().toAbsolutePath().normalize();
        String display = absolute.startsWith(data) ? data.relativize(absolute).toString() : absolute.toString();
        return Component.text(display)
                .hoverEvent(HoverEvent.showText(Component.translatable("chat.copy.click")))
                .clickEvent(ClickEvent.copyToClipboard(absolute.toString()));
    }

    protected final Component translated(CommandSourceStack source, String key, Component... arguments) {
        TranslatableComponent message = Component.translatable("command.resource." + key).arguments(arguments);
        return this.plugin().translationManager().render(message, source.locale());
    }

    protected final Component origin(CommandSourceStack source, PackEntry entry) {
        Component label = this.translated(source, "source." + entry.sourceType().name().toLowerCase(Locale.ROOT));
        return entry.owner() == null ? label : label.append(Component.text(" · " + entry.owner(), NamedTextColor.GRAY));
    }

    protected final Component diagnostic(CommandSourceStack source, PackDiagnostic issue) {
        Component[] args = issue.arguments().stream().map(Component::text).toArray(Component[]::new);
        return this.plugin().translationManager().render(Component.translatable(issue.key()).arguments(args), source.locale());
    }

    protected final Component status(CommandSourceStack source, PackEntry entry) {
        Component status = this.translated(source, "status." + entry.status().name().toLowerCase(Locale.ROOT));
        if (entry.reason() != null) {
            return status.append(Component.text(" · ", NamedTextColor.DARK_GRAY)).append(this.diagnostic(source, entry.reason()).colorIfAbsent(NamedTextColor.GRAY));
        }
        return status;
    }

    protected final Component link(CommandSourceStack source, String featureId, String argument, Component label) {
        CommandFeature feature = this.commandManager().features().value(featureId);
        CommandConfig config = feature == null ? null : feature.commandConfig();
        if (config == null || config.getUsages().isEmpty() || (config.getPermission() != null && !source.hasPermission(config.getPermission()))) {
            return label;
        }
        String command = config.getUsages().getFirst() + " " + argument;
        return label.clickEvent(ClickEvent.runCommand(command)).hoverEvent(HoverEvent.showText(Component.text(command)));
    }

    protected final Component infoLink(CommandSourceStack source, String id) {
        return this.link(source, "info_resource", id, Component.text(id));
    }

    protected static Component withVersion(Component label, @Nullable String version) {
        if (version == null || version.isBlank()) {
            return label;
        }
        String prefix = version.startsWith("v") || version.startsWith("V") ? " " : " v";
        return label.append(Component.text(prefix + version, NamedTextColor.GRAY));
    }

    protected final Component links(CommandSourceStack source, List<String> ids) {
        return this.links(source, ids, Map.of());
    }

    protected final Component links(CommandSourceStack source, List<String> ids, Map<String, String> versions) {
        return Component.join(JoinConfiguration.separator(Component.text(", ", NamedTextColor.GRAY)), ids.stream().map(id -> {
            Component link = this.infoLink(source, id);
            String version = versions.get(id);
            return version == null || version.equals("*") ? link : link.append(Component.text(" " + version, NamedTextColor.GRAY));
        }).toList());
    }
}
