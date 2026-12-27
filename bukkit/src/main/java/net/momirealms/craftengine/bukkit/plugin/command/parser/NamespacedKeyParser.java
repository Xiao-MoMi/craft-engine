package net.momirealms.craftengine.bukkit.plugin.command.parser;

import net.momirealms.craftengine.core.plugin.command.CommandContext;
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
        return new NamespacedKey(identifier.getNamespace(argument), identifier.getPath(argument));
    }

    @Override
    public Collection<Suggestion> suggest(CommandContext context, String input) {
        return SUGGESTIONS;
    }
}
