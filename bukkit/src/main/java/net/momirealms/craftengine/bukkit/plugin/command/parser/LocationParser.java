package net.momirealms.craftengine.bukkit.plugin.command.parser;

import net.momirealms.craftengine.core.plugin.command.CommandContext;
import net.momirealms.craftengine.core.plugin.command.CommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.parser.ArgumentParser;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.proxy.minecraft.commands.arguments.coordinates.CoordinatesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.Vec3Proxy;
import org.bukkit.Location;
import org.bukkit.World;

public final class LocationParser implements ArgumentParser<Location> {
    public static final LocationParser INSTANCE = new LocationParser();

    private LocationParser() {
    }

    @Override
    public Location parse(CommandContext context, Object argument) {
        CommandSourceStack source = context.source();
        Object position = CoordinatesProxy.INSTANCE.getPosition(argument, source.minecraftSource());
        WorldPosition origin = source.position();
        Vec3Proxy vec = Vec3Proxy.INSTANCE;
        return new Location(
                (World) origin.world().platformWorld(),
                vec.getX(position),
                vec.getY(position),
                vec.getZ(position),
                origin.yRot(),
                origin.xRot()
        );
    }
}
