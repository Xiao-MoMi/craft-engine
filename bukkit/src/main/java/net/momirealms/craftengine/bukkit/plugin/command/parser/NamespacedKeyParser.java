package net.momirealms.craftengine.bukkit.plugin.command.parser;

import com.mojang.brigadier.arguments.ArgumentType;
import io.papermc.paper.command.brigadier.argument.ArgumentTypes;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.plugin.command.CommandContext;
import net.momirealms.craftengine.core.plugin.command.CommandParseException;
import net.momirealms.craftengine.core.plugin.command.Suggestion;
import net.momirealms.craftengine.core.plugin.command.parser.ArgumentParser;
import org.bukkit.NamespacedKey;

import java.util.Collection;
import java.util.List;
import java.util.regex.Pattern;

@SuppressWarnings("UnstableApiUsage")
public final class NamespacedKeyParser implements ArgumentParser<NamespacedKey> {
    public static final NamespacedKeyParser INSTANCE = new NamespacedKeyParser();
    private static final Pattern NAMESPACE = Pattern.compile("[a-z0-9._-]+");
    private static final Pattern KEY = Pattern.compile("[a-z0-9/._-]+");
    private static final List<Suggestion> SUGGESTIONS = List.of(Suggestion.suggestion(NamespacedKey.MINECRAFT + ":"));

    private NamespacedKeyParser() {}

    @Override
    public NamespacedKey parse(CommandContext<?> context, String input) {
        int separator = input.indexOf(':');
        String namespace = separator == -1 ? NamespacedKey.MINECRAFT : input.substring(0, separator);
        String key = input.substring(separator + 1);
        if (!NAMESPACE.matcher(namespace).matches()) {
            throw new CommandParseException("argument.parse.failure.namespacedkey.namespace", Component.text(input));
        }
        if (!KEY.matcher(key).matches()) {
            throw new CommandParseException("argument.parse.failure.namespacedkey.key", Component.text(input));
        }
        return new NamespacedKey(namespace, key);
    }

    @Override
    public ArgumentType<?> clientType() {
        return ArgumentTypes.namespacedKey();
    }

    @Override
    public Collection<Suggestion> suggest(CommandContext<?> context, String input) {
        return SUGGESTIONS;
    }
}
