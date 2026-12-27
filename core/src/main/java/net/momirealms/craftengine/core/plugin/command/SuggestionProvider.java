package net.momirealms.craftengine.core.plugin.command;

import java.util.Collection;

@FunctionalInterface
public interface SuggestionProvider<C> {

    Collection<Suggestion> suggest(CommandContext<C> context, String input);
}
