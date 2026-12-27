package net.momirealms.craftengine.bukkit.plugin.command.parser;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.CommandContext;
import net.momirealms.craftengine.core.plugin.command.CommandParseException;
import net.momirealms.craftengine.core.plugin.command.Suggestion;
import net.momirealms.craftengine.core.plugin.command.parser.ArgumentParser;
import net.momirealms.craftengine.proxy.minecraft.commands.arguments.selector.EntitySelectorParserProxy;
import net.momirealms.craftengine.proxy.minecraft.commands.arguments.selector.EntitySelectorProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Function;

public final class SelectorParser<T> implements ArgumentParser<T> {
    public static final SelectorParser<Player> PLAYER = new SelectorParser<>(true, entities -> (Player) entities.getFirst());
    public static final SelectorParser<Collection<Player>> PLAYERS = new SelectorParser<>(true, SelectorParser::toPlayers);
    public static final SelectorParser<Collection<Entity>> ENTITIES = new SelectorParser<>(false, entities -> entities);

    private final boolean playersOnly;
    private final Function<List<Entity>, T> mapper;

    private SelectorParser(boolean playersOnly, Function<List<Entity>, T> mapper) {
        this.playersOnly = playersOnly;
        this.mapper = mapper;
    }

    private static Collection<Player> toPlayers(List<Entity> entities) {
        List<Player> players = new ArrayList<>(entities.size());
        for (Entity entity : entities) {
            players.add((Player) entity);
        }
        return players;
    }

    @Override
    public T parse(CommandContext context, String input) {
        StringReader reader = new StringReader(input);
        List<?> selected;
        try {
            Object parser = EntitySelectorParserProxy.INSTANCE.newInstance(reader, true);
            Object selector = EntitySelectorParserProxy.INSTANCE.parse(parser, true);
            if (reader.canRead()) {
                throw new CommandParseException(Component.text("Spurious trailing data in selector: " + input));
            }
            selected = EntitySelectorProxy.INSTANCE.findEntities(selector, context.source().minecraftSource());
        } catch (CommandSyntaxException e) {
            throw new CommandParseException(Component.text(e.getRawMessage().getString()));
        }
        if (selected.isEmpty()) {
            throw new CommandParseException(this.playersOnly ? "argument.entity.notfound.player" : "argument.entity.notfound.entity");
        }
        List<Entity> entities = new ArrayList<>(selected.size());
        for (Object handle : selected) {
            Entity entity = EntityProxy.INSTANCE.getBukkitEntity(handle);
            if (this.playersOnly && !(entity instanceof Player)) {
                throw new CommandParseException(Component.translatable("argument.player.entities", "Only players may be affected by this command, but the provided selector includes entities"));
            }
            entities.add(entity);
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
    public Collection<Suggestion> suggest(CommandContext context, String input) {
        List<Suggestion> suggestions = new ArrayList<>();
        BukkitCommandSourceStack source = (BukkitCommandSourceStack) context.source();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (source.canSee(player)) {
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
}
