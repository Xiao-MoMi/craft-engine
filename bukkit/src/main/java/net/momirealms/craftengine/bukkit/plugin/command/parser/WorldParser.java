package net.momirealms.craftengine.bukkit.plugin.command.parser;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.plugin.command.CommandContext;
import net.momirealms.craftengine.core.plugin.command.CommandParseException;
import net.momirealms.craftengine.core.plugin.command.Suggestion;
import net.momirealms.craftengine.core.plugin.command.parser.ArgumentParser;
import org.bukkit.Bukkit;
import org.bukkit.World;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public final class WorldParser implements ArgumentParser<World> {
    public static final WorldParser INSTANCE = new WorldParser();

    private WorldParser() {}

    @Override
    public World parse(CommandContext<?> context, String input) {
        World world = Bukkit.getWorld(input);
        if (world == null) {
            throw new CommandParseException("argument.parse.failure.world", Component.text(input));
        }
        return world;
    }

    @Override
    public ArgumentType<?> clientType() {
        return StringArgumentType.word();
    }

    @Override
    public Collection<Suggestion> suggest(CommandContext<?> context, String input) {
        List<World> worlds = Bukkit.getWorlds();
        List<Suggestion> suggestions = new ArrayList<>(worlds.size());
        for (World world : worlds) {
            suggestions.add(Suggestion.suggestion(world.getName()));
        }
        return suggestions;
    }
}
