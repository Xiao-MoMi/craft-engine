package net.momirealms.craftengine.bukkit.plugin.command.parser;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.plugin.command.CommandContext;
import net.momirealms.craftengine.core.plugin.command.CommandParseException;
import net.momirealms.craftengine.core.plugin.command.Suggestion;
import net.momirealms.craftengine.core.plugin.command.parser.ArgumentParser;
import net.momirealms.craftengine.proxy.minecraft.resources.IdentifierProxy;
import org.bukkit.NamespacedKey;

import java.util.Collection;
import java.util.List;

public final class NamespacedKeyParser implements ArgumentParser<NamespacedKey> {
    public static final NamespacedKeyParser INSTANCE = new NamespacedKeyParser();
    private static final List<Suggestion> SUGGESTIONS = List.of(Suggestion.suggestion(NamespacedKey.MINECRAFT + ":"));

    private NamespacedKeyParser() {}

    @Override
    public NamespacedKey parse(CommandContext context, Object argument) {
        IdentifierProxy identifier = IdentifierProxy.INSTANCE;
        String namespace = identifier.getNamespace(argument);
        String path = identifier.getPath(argument);
        if (path.isEmpty()) {
            throw new CommandParseException("argument.parse.failure.namespacedkey.key", Component.text(namespace + ":"));
        }
        try {
            return new NamespacedKey(namespace, path);
        } catch (IllegalArgumentException e) {
            throw new CommandParseException("argument.parse.failure.namespacedkey.key", Component.text(namespace + ":" + path));
        }
    }

    @Override
    public Collection<Suggestion> suggest(CommandContext context, String input) {
        return SUGGESTIONS;
    }
}
