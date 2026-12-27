package net.momirealms.craftengine.bukkit.plugin.command.parser;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.plugin.command.CommandContext;
import net.momirealms.craftengine.core.plugin.command.CommandParseException;
import net.momirealms.craftengine.core.plugin.command.Suggestion;
import net.momirealms.craftengine.core.plugin.command.parser.ArgumentParser;
import org.bukkit.Location;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public final class LocationParser implements ArgumentParser<Location> {
    public static final LocationParser INSTANCE = new LocationParser();
    private static final int AXES = 3;

    private LocationParser() {}

    @Override
    public Location parse(CommandContext context, String input) {
        String[] tokens = input.split(" ");
        if (tokens.length != AXES) {
            throw new CommandParseException(
                    "argument.parse.failure.location.invalid_format",
                    Component.text(input),
                    Component.text("x"),
                    Component.text("y"),
                    Component.text("z")
            );
        }
        int locals = 0;
        double[] values = new double[AXES];
        for (int i = 0; i < AXES; i++) {
            if (tokens[i].startsWith("^")) {
                locals++;
            }
            values[i] = parseCoordinate(tokens[i]);
        }
        if (locals != 0 && locals != AXES) {
            throw new CommandParseException("argument.parse.failure.location.mixed_local_absolute");
        }
        if (locals == AXES) {
            return addLocal(LocationUtils.toLocation(context.source().anchoredPosition()), values);
        }
        Location origin = LocationUtils.toLocation(context.source().position());
        origin.setX(tokens[0].startsWith("~") ? origin.getX() + values[0] : values[0]);
        origin.setY(tokens[1].startsWith("~") ? origin.getY() + values[1] : values[1]);
        origin.setZ(tokens[2].startsWith("~") ? origin.getZ() + values[2] : values[2]);
        return origin;
    }

    private static double parseCoordinate(String token) {
        String number = token.startsWith("~") || token.startsWith("^") ? token.substring(1) : token;
        if (number.isEmpty() && !token.isEmpty()) {
            return 0;
        }
        try {
            double value = Double.parseDouble(number);
            if (Double.isFinite(value)) {
                return value;
            }
        } catch (NumberFormatException ignored) {
        }
        throw new CommandParseException(
                "argument.parse.failure.number",
                Component.text(token),
                Component.text(String.valueOf(-Double.MAX_VALUE)),
                Component.text(String.valueOf(Double.MAX_VALUE))
        );
    }

    private static Location addLocal(Location origin, double[] values) {
        double yaw = Math.toRadians(origin.getYaw() + 90);
        double pitch = Math.toRadians(-origin.getPitch());
        double upPitch = Math.toRadians(-origin.getPitch() + 90);
        Vector forward = new Vector(Math.cos(yaw) * Math.cos(pitch), Math.sin(pitch), Math.sin(yaw) * Math.cos(pitch));
        Vector up = new Vector(Math.cos(yaw) * Math.cos(upPitch), Math.sin(upPitch), Math.sin(yaw) * Math.cos(upPitch));
        Vector left = forward.getCrossProduct(up).multiply(-1);
        return origin.add(left.multiply(values[0]).add(up.multiply(values[1])).add(forward.multiply(values[2])));
    }

    @Override
    public int findEnd(String input, int start) {
        int end = start - 1;
        for (int i = 0; i < AXES && end < input.length(); i++) {
            end = ArgumentParser.tokenEnd(input, end + 1);
        }
        return end;
    }

    @Override
    public Collection<Suggestion> suggest(CommandContext context, String input) {
        if (!input.isEmpty() && !input.endsWith(" ")) {
            return List.of();
        }
        int typed = input.isEmpty() ? 0 : input.split(" ").length;
        List<Suggestion> suggestions = new ArrayList<>(AXES);
        StringBuilder builder = new StringBuilder(input);
        for (int i = typed; i < AXES; i++) {
            builder.append(i == typed ? "~" : " ~");
            suggestions.add(Suggestion.suggestion(builder.toString()));
        }
        return suggestions;
    }
}
