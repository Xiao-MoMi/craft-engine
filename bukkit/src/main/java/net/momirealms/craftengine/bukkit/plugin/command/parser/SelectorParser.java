package net.momirealms.craftengine.bukkit.plugin.command.parser;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandSourceStack;
import net.momirealms.craftengine.bukkit.util.ComponentUtils;
import net.momirealms.craftengine.core.plugin.command.CommandContext;
import net.momirealms.craftengine.core.plugin.command.CommandParseException;
import net.momirealms.craftengine.core.plugin.command.Suggestion;
import net.momirealms.craftengine.core.plugin.command.parser.ArgumentParser;
import net.momirealms.craftengine.core.util.AdventureHelper;
import net.momirealms.craftengine.proxy.minecraft.commands.arguments.selector.EntitySelectorProxy;
import net.momirealms.craftengine.proxy.minecraft.network.chat.ComponentProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public final class SelectorParser<T> implements ArgumentParser<T> {
    public static final SelectorParser<Player> PLAYER = new SelectorParser<>((selector, source) ->
            (Player) EntityProxy.INSTANCE.getBukkitEntity(EntitySelectorProxy.INSTANCE.findSinglePlayer(selector, source)));
    public static final SelectorParser<Collection<Player>> PLAYERS = new SelectorParser<>((selector, source) ->
            entities(EntitySelectorProxy.INSTANCE.findPlayers(selector, source), Player.class));
    public static final SelectorParser<Collection<Entity>> ENTITIES = new SelectorParser<>((selector, source) ->
            entities(EntitySelectorProxy.INSTANCE.findEntities(selector, source), Entity.class));

    private final Resolver<T> resolver;

    private SelectorParser(Resolver<T> resolver) {
        this.resolver = resolver;
    }

    private static <E extends Entity> Collection<E> entities(List<?> selected, Class<E> type) {
        if (selected.isEmpty()) {
            throw new CommandParseException(type == Player.class ? "argument.entity.notfound.player" : "argument.entity.notfound.entity");
        }
        List<E> entities = new ArrayList<>(selected.size());
        for (Object handle : selected) {
            entities.add(type.cast(EntityProxy.INSTANCE.getBukkitEntity(handle)));
        }
        return entities;
    }

    @Override
    public T parse(CommandContext context, Object argument) {
        try {
            return this.resolver.resolve(argument, context.source().minecraftSource());
        } catch (CommandSyntaxException e) {
            if (!ComponentProxy.CLASS.isInstance(e.getRawMessage())) {
                throw new CommandParseException(Component.text(e.getRawMessage().getString()));
            }
            throw new CommandParseException(AdventureHelper.jsonElementToComponent(ComponentUtils.minecraftToJsonElement(e.getRawMessage())));
        }
    }

    @Override
    public Collection<Suggestion> suggest(CommandContext context, String input) {
        BukkitCommandSourceStack source = (BukkitCommandSourceStack) context.source();
        List<Suggestion> suggestions = new ArrayList<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (source.canSee(player)) {
                suggestions.add(Suggestion.suggestion(player.getName()));
            }
        }
        return suggestions;
    }

    @FunctionalInterface
    private interface Resolver<T> {
        T resolve(Object selector, Object source) throws CommandSyntaxException;
    }
}
