package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.bukkit.plugin.command.parser.WorldParser;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.Suggestion;
import net.momirealms.craftengine.core.plugin.command.parser.EnumParser;
import net.momirealms.craftengine.core.plugin.command.parser.StringParser;
import net.momirealms.craftengine.core.util.Tristate;
import net.momirealms.craftengine.core.world.CEWorld;
import org.bukkit.World;

import java.util.List;
import java.util.Locale;

import static net.momirealms.craftengine.core.plugin.locale.MessageConstants.*;
import static net.momirealms.craftengine.core.world.WorldSettings.SETTINGS;

public final class WorldSettingsCommand extends BukkitCommandFeature {
    private static final List<Suggestion> SUGGESTIONS = SETTINGS.stream().map(Suggestion::suggestion).toList();

    public WorldSettingsCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .required("world", WorldParser.INSTANCE)
                .required("setting", StringParser.SINGLE, (context, input) -> SUGGESTIONS)
                .optional("value", EnumParser.enumParser(Tristate.class))
                .handler(context -> {
                    World world = context.get("world");
                    String setting = context.get("setting");
                    if (!SETTINGS.contains(setting)) {
                        this.handleFailure(context, COMMAND_WORLD_SETTINGS_FAILURE, Component.text(setting));
                        return;
                    }
                    CEWorld ceWorld = BukkitAdaptor.adapt(world).storageWorld();
                    Tristate value = context.getOrDefault("value", null);
                    if (value != null) {
                        ceWorld.settings.set(setting, value);
                        if (!ceWorld.trySaveSettings()) {
                            this.handleFailure(context, COMMAND_WORLD_SETTINGS_SAVE_FAILURE, Component.text(world.getName()));
                            return;
                        }
                        this.handleSuccess(context, COMMAND_WORLD_SETTINGS_SET_SUCCESS, Component.text(setting), Component.text(value.name().toLowerCase(Locale.ROOT)));
                    } else {
                        Tristate state = ceWorld.settings.get(setting);
                        if (state != null) {
                            handleFeedback(context, COMMAND_WORLD_SETTINGS_GET_SUCCESS, Component.text(setting), Component.text(state.name().toLowerCase(Locale.ROOT)));
                        }
                    }
                });
    }

    @Override
    public String getFeatureID() {
        return "world_settings";
    }
}
