package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.bukkit.plugin.command.parser.NamespacedKeyParser;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.Suggestion;
import net.momirealms.craftengine.core.plugin.config.IdConfigParser;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import net.momirealms.craftengine.core.registry.BuiltInRegistries;
import net.momirealms.craftengine.core.registry.Holder;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.NamespacedKey;

import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Map;

public final class SearchResourceCommand extends BukkitCommandFeature {

    public SearchResourceCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .required("type", NamespacedKeyParser.INSTANCE, (context, input) -> BuiltInRegistries.CONFIG_PARSER.entrySet().stream()
                        .map(Map.Entry::getValue)
                        .filter(v -> v instanceof IdConfigParser parser && parser.supportSearch())
                        .map(parserType -> Suggestion.suggestion(parserType.type().asString()))
                        .toList())
                .required("resource", NamespacedKeyParser.INSTANCE, (context, input) -> {
                    NamespacedKey parserKey = context.get("type");
                    Collection<Key> keys = BuiltInRegistries.CONFIG_PARSER.get(KeyUtils.namespacedKeyToKey(parserKey))
                            .map(Holder.Reference::value)
                            .filter(it -> it instanceof IdConfigParser parser && parser.supportSearch())
                            .map(it -> ((IdConfigParser) it).registeredKeys())
                            .orElse(null);
                    if (keys == null || keys.isEmpty()) {
                        return List.of();
                    } else {
                        return keys.stream()
                                .map(parserType -> Suggestion.suggestion(parserType.asString()))
                                .toList();
                    }
                })
                .handler(context -> {
                    NamespacedKey parserKey = context.get("type");
                    IdConfigParser parser = (IdConfigParser) BuiltInRegistries.CONFIG_PARSER.get(KeyUtils.namespacedKeyToKey(parserKey))
                            .map(Holder.Reference::value)
                            .filter(it -> it instanceof IdConfigParser p && p.supportSearch())
                            .orElse(null);
                    // Parser 不存在
                    if (parser == null) {
                        this.handleFailure(context, MessageConstants.COMMAND_RESOURCE_SEARCH_PARSER_NOT_FOUND, Component.text(parserKey.toString()));
                        return;
                    }
                    // Resource 不存在
                    NamespacedKey resourceKey = context.get("resource");
                    Path path = parser.pathById(KeyUtils.namespacedKeyToKey(resourceKey));
                    if (path == null) {
                        this.handleFailure(context, MessageConstants.COMMAND_RESOURCE_SEARCH_RESOURCE_NOT_FOUND, Component.text(resourceKey.toString()));
                        return;
                    }

                    Path absolute = path.toAbsolutePath().normalize();
                    String shortenPath = this.shortenPath(absolute);
                    String absolutePath = absolute.toString();
                    Component clickablePath = Component.text(shortenPath)
                            .color(NamedTextColor.GOLD)
                            .hoverEvent(HoverEvent.showText(Component.translatable("chat.copy.click", NamedTextColor.WHITE)))
                            .clickEvent(ClickEvent.copyToClipboard(absolutePath));
                    handleFeedback(context, MessageConstants.COMMAND_RESOURCE_SEARCH_SUCCESS, Component.text(resourceKey.toString()), clickablePath);
                });
    }

    @Override
    public String getFeatureID() {
        return "search_resource";
    }

    private String shortenPath(Path path) {
        Path data = this.plugin().dataFolderPath().toAbsolutePath().normalize();
        if (path.getFileSystem() == data.getFileSystem()) {
            return path.startsWith(data.resolve("resources")) ? data.relativize(path).toString() : path.toString();
        }
        if (path.getNameCount() > 0 && path.getName(0).toString().equals("resources")) {
            return path.subpath(0, path.getNameCount()).toString();
        }
        return path.toString();
    }
}
