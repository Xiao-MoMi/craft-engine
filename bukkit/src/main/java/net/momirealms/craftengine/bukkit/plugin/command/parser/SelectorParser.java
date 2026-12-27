package net.momirealms.craftengine.bukkit.plugin.command.parser;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.papermc.paper.command.brigadier.argument.ArgumentTypes;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.plugin.command.CommandContext;
import net.momirealms.craftengine.core.plugin.command.CommandParseException;
import net.momirealms.craftengine.core.plugin.command.Suggestion;
import net.momirealms.craftengine.core.plugin.command.parser.ArgumentParser;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

@SuppressWarnings("UnstableApiUsage")
public final class SelectorParser<T> implements ArgumentParser<T> {
    public static final SelectorParser<Player> PLAYER = new SelectorParser<>(
            true, entities -> (Player) entities.getFirst(), () -> ArgumentTypes.player()
    );
    public static final SelectorParser<Collection<Player>> PLAYERS = new SelectorParser<>(
            true, SelectorParser::toPlayers, () -> ArgumentTypes.players()
    );
    public static final SelectorParser<Collection<Entity>> ENTITIES = new SelectorParser<>(
            false, entities -> entities, () -> ArgumentTypes.entities()
    );

    private final boolean playersOnly;
    private final Function<List<Entity>, T> mapper;
    private final Supplier<ArgumentType<?>> clientType;

    private SelectorParser(boolean playersOnly, Function<List<Entity>, T> mapper, Supplier<ArgumentType<?>> clientType) {
        this.playersOnly = playersOnly;
        this.mapper = mapper;
        this.clientType = clientType;
    }

    private static Collection<Player> toPlayers(List<Entity> entities) {
        List<Player> players = new ArrayList<>(entities.size());
        for (Entity entity : entities) {
            players.add((Player) entity);
        }
        return players;
    }

    @Override
    public T parse(CommandContext<?> context, String input) {
        List<Entity> entities;
        try {
            entities = Bukkit.selectEntities((CommandSender) context.sender(), input);
        } catch (IllegalArgumentException e) {
            String message = e.getCause() instanceof CommandSyntaxException syntaxException ? syntaxException.getRawMessage().getString() : e.getMessage();
            throw new CommandParseException(Component.text(message));
        }
        if (entities.isEmpty()) {
            throw new CommandParseException(this.playersOnly ? "argument.entity.notfound.player" : "argument.entity.notfound.entity");
        }
        if (this.playersOnly) {
            for (Entity entity : entities) {
                if (!(entity instanceof Player)) {
                    throw new CommandParseException(Component.translatable("argument.player.entities", "Only players may be affected by this command, but the provided selector includes entities"));
                }
            }
        }
        if (this == PLAYER && entities.size() > 1) {
            throw new CommandParseException(Component.translatable("argument.player.toomany", "Only one player is allowed, but the provided selector allows more than one"));
        }
        return this.mapper.apply(entities);
    }

    // 选择器的方括号参数中可以包含空格，例如 @a[name="a b"]
    @Override
    public int findEnd(String input, int start) {
        int depth = 0;
        char quote = 0;
        for (int i = start; i < input.length(); i++) {
            char c = input.charAt(i);
            if (quote != 0) {
                if (c == '\\') {
                    i++;
                } else if (c == quote) {
                    quote = 0;
                }
            } else if ((c == '"' || c == '\'') && (depth > 0 || i == start)) {
                quote = c;
            } else if (c == '[' || c == '{') {
                depth++;
            } else if (c == ']' || c == '}') {
                depth--;
            } else if (c == ' ' && depth <= 0) {
                return i;
            }
        }
        return input.length();
    }

    @Override
    public ArgumentType<?> clientType() {
        return this.clientType.get();
    }

    @Override
    public Collection<Suggestion> suggest(CommandContext<?> context, String input) {
        List<Suggestion> suggestions = new ArrayList<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!(context.sender() instanceof Player sender) || sender.canSee(player)) {
                suggestions.add(Suggestion.suggestion(player.getName()));
            }
        }
        suggestions.add(Suggestion.suggestion("@a"));
        suggestions.add(Suggestion.suggestion("@p"));
        suggestions.add(Suggestion.suggestion("@r"));
        suggestions.add(Suggestion.suggestion("@s"));
        if (!this.playersOnly) {
            suggestions.add(Suggestion.suggestion("@e"));
        }
        return suggestions;
    }

    @Override
    public boolean hasClientSuggestions() {
        return true;
    }
}
