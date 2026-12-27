package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.Suggestion;
import net.momirealms.craftengine.core.plugin.command.parser.EnumParser;
import net.momirealms.craftengine.core.plugin.command.parser.StringParser;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import net.momirealms.craftengine.core.util.Tristate;

public final class PackPreferencePlayerCommand extends BukkitCommandFeature {
    public static final String PACK_PERMISSION_PREFIX = "ce.resourcepack.pack.";

    public PackPreferencePlayerCommand(CraftEngineCommandManager manager, CraftEngine plugin) {
        super(manager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .playerOnly()
                .required("action", EnumParser.enumParser(Action.class))
                .required("pack", StringParser.GREEDY, (context, input) -> plugin().packManager().resourcePackHosts().keySet().stream()
                                .filter(id -> context.source().hasPermission(PACK_PERMISSION_PREFIX + id))
                                .map(Suggestion::suggestion).toList())
                .handler(context -> {
                    CommandSourceStack source = context.source();
                    String pack = context.get("pack");
                    Action action = context.get("action");
                    if (!source.hasPermission(PACK_PERMISSION_PREFIX + pack)) {
                        this.handleFailure(context, MessageConstants.COMMAND_PACK_PREFERENCE_NO_PERMISSION, Component.text(pack));
                        return;
                    }
                    BukkitServerPlayer player = this.requirePlayer(context);
                    String playerName = player.name();
                    this.plugin().packManager().setPackPreference(player.uuid(), pack, action.state()).whenComplete((changed, error) -> this.runForSender(source, () -> {
                        if (error != null) {
                            plugin().logger().warn("Failed to save resource pack preference for " + playerName, error);
                            this.handleFeedback(source, MessageConstants.COMMAND_PACK_PREFERENCE_FAILURE, Component.text(pack));
                        } else if (!changed) {
                            this.handleFeedback(source, MessageConstants.COMMAND_PACK_PREFERENCE_UNCHANGED, Component.text(pack));
                        } else {
                            this.handleSuccess(context, switch (action) {
                                case ENABLE -> MessageConstants.COMMAND_PACK_PREFERENCE_ENABLED;
                                case DISABLE -> MessageConstants.COMMAND_PACK_PREFERENCE_DISABLED;
                                case RESET -> MessageConstants.COMMAND_PACK_PREFERENCE_RESET;
                            }, Component.text(pack));
                        }
                    }));
                });
    }

    @Override
    public String getFeatureID() {
        return "pack_preference_player";
    }

    public enum Action {
        ENABLE,
        DISABLE,
        RESET;

        public Tristate state() {
            return switch (this) {
                case ENABLE -> Tristate.TRUE;
                case DISABLE -> Tristate.FALSE;
                case RESET -> Tristate.UNDEFINED;
            };
        }
    }
}
