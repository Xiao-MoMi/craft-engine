package net.momirealms.craftengine.bukkit.plugin.command.debug;

import com.google.gson.JsonElement;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.bukkit.plugin.command.parser.NamespacedKeyParser;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.bukkit.util.RegistryUtils;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CommandContext;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.Suggestion;
import net.momirealms.craftengine.core.plugin.command.parser.EnumParser;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.minecraft.core.RegistryProxy;
import net.momirealms.craftengine.proxy.minecraft.core.registries.BuiltInRegistriesProxy;
import net.momirealms.sparrow.nbt.Tag;
import org.bukkit.NamespacedKey;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.List;

public final class DebugItemComponentCommand extends BukkitCommandFeature<CommandSender> {
    private final List<Suggestion> componentSuggestions;

    public DebugItemComponentCommand(CraftEngineCommandManager<CommandSender> commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
        this.componentSuggestions = VersionHelper.COMPONENT_RELEASE
                ? RegistryProxy.INSTANCE.keySet(BuiltInRegistriesProxy.DATA_COMPONENT_TYPE).stream()
                  .map(Object::toString)
                  .map(Suggestion::suggestion)
                  .toList()
                : List.of();
    }

    @Override
    public Command.Builder<? extends CommandSender> assembleCommand(Command.Builder<CommandSender> builder) {
        return builder
                .senderType(Player.class)
                .required("component", NamespacedKeyParser.INSTANCE, (context, input) -> DebugItemComponentCommand.this.componentSuggestions)
                .required("format", EnumParser.enumParser(OutputFormat.class))
                .handler(context -> {
                    BukkitServerPlayer serverPlayer = BukkitAdaptor.adapt(context.sender());
                    if (serverPlayer == null) return;

                    Item itemInHand = serverPlayer.getItemInHand(InteractionHand.MAIN_HAND);
                    if (itemInHand.isEmpty()) {
                        sendError(context, "The main hand is empty");
                        return;
                    }

                    NamespacedKey componentKey = context.get("component");
                    Object componentType = RegistryUtils.getRegistryValue(
                            BuiltInRegistriesProxy.DATA_COMPONENT_TYPE,
                            KeyUtils.toIdentifier(KeyUtils.namespacedKeyToKey(componentKey))
                    );
                    if (componentType == null) {
                        sendError(context, "Unknown data component type '" + componentKey + "'");
                        return;
                    }
                    if (itemInHand.getExactComponent(componentType) == null) {
                        sendError(context, "The held item does not have component '" + componentKey + "'");
                        return;
                    }

                    OutputFormat format = context.get("format");
                    String serialized = format.serialize(itemInHand, componentType);
                    if (serialized == null) {
                        sendError(context, "Failed to serialize component '" + componentKey + "' as " + format.name());
                        return;
                    }

                    String value = format.prefix + serialized;
                    var sender = plugin().senderFactory().wrap(context.sender());
                    sender.sendMessage(DebugCommandOutput.title("Item Component"));
                    sender.sendMessage(DebugCommandOutput.value("Component", componentKey));
                    sender.sendMessage(DebugCommandOutput.value("Format", format.name()));
                    sender.sendMessage(DebugCommandOutput.value("Value", DebugCommandOutput.copyable(serialized, value)));
                });
    }

    private void sendError(CommandContext<? extends CommandSender> context, String message) {
        plugin().senderFactory().wrap(context.sender()).sendMessage(DebugCommandOutput.error(message));
    }

    @Override
    public String getFeatureID() {
        return "debug_item_component";
    }

    @Override
    public boolean isAvailable() {
        return VersionHelper.COMPONENT_RELEASE;
    }

    private enum OutputFormat {
        JSON("(json) ") {
            @Override
            String serialize(Item item, Object componentType) {
                JsonElement json = item.getComponentAsJson(componentType);
                return json == null ? null : GsonHelper.toString(json);
            }
        },
        SNBT("(snbt) ") {
            @Override
            String serialize(Item item, Object componentType) {
                Tag tag = item.getComponentAsSparrowTag(componentType);
                return tag == null ? null : tag.toString();
            }
        };

        private final String prefix;

        OutputFormat(String prefix) {
            this.prefix = prefix;
        }

        abstract String serialize(Item item, Object componentType);
    }
}
