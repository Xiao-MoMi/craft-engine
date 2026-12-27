package net.momirealms.craftengine.core.plugin.command;

import java.util.Collection;

@FunctionalInterface
public interface SuggestionProvider {

    Collection<Suggestion> suggest(CommandContext context, String input);
}
