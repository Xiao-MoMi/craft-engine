package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.item.BukkitItemManager;
import net.momirealms.craftengine.bukkit.item.DataComponentTypes;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.bukkit.plugin.command.parser.NamespacedKeyParser;
import net.momirealms.craftengine.bukkit.plugin.command.parser.SelectorParser;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.bukkit.util.PlayerUtils;
import net.momirealms.craftengine.core.item.*;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CommandFlag;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.FlagKeys;
import net.momirealms.craftengine.core.plugin.command.Suggestion;
import net.momirealms.craftengine.core.plugin.command.parser.NumberParser;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import net.momirealms.craftengine.core.sound.SoundData;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.minecraft.core.HolderProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundSoundPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.sounds.SoundEventsProxy;
import net.momirealms.craftengine.proxy.minecraft.sounds.SoundSourceProxy;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class TotemAnimationCommand extends BukkitCommandFeature {

    public TotemAnimationCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    public static Object fixTotemSoundPacket() {
        return TotemSoundPacketHolder.PACKET;
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .flag(FlagKeys.SILENT_FLAG)
                .flag(CommandFlag.of("no-sound"))
                .required("players", SelectorParser.PLAYERS)
                .required("id", NamespacedKeyParser.INSTANCE, (context, input) -> {
                    if (VersionHelper.isOrAbove1_21_2) {
                        List<Suggestion> suggestions = new ArrayList<>(BukkitItemManager.instance().cachedTotemSuggestions());
                        for (Key vanillaItem : BukkitItemManager.instance().vanillaItems()) {
                            suggestions.add(Suggestion.suggestion(vanillaItem.asString()));
                        }
                        return suggestions;
                    } else {
                        return BukkitItemManager.instance().cachedTotemSuggestions();
                    }
                })
                .optional("sound", NamespacedKeyParser.INSTANCE, (context, input) -> plugin().soundManager().cachedSoundSuggestions())
                .optional("volume", NumberParser.floatParser(0f))
                .optional("pitch", NumberParser.floatParser(0f, 2f))
                .optional("min-volume", NumberParser.floatParser(0f))
                .optional("min-pitch", NumberParser.floatParser(0f, 2f))
                .handler(context -> {
                    Collection<Player> players = context.get("players");
                    NamespacedKey namespacedKey = context.get("id");
                    Key key = KeyUtils.namespacedKeyToKey(namespacedKey);
                    Optional<? extends BuildableItem> buildableItem = plugin().itemManager().getBuildableItem(key);
                    if (buildableItem.isEmpty()) {
                        handleFeedback(context, MessageConstants.COMMAND_TOTEM_NOT_TOTEM, Component.text(key.asString()));
                        return;
                    }
                    if (!VersionHelper.isOrAbove1_21_2) {
                        if (buildableItem.get() instanceof ItemDefinition definition) {
                            if (!definition.material().equals(ItemKeys.TOTEM_OF_UNDYING)) {
                                handleFeedback(context, MessageConstants.COMMAND_TOTEM_NOT_TOTEM, Component.text(key.asString()));
                                return;
                            }
                        } else if (!buildableItem.get().buildItem(ItemBuildContext.empty()).vanillaId().equals(ItemKeys.TOTEM_OF_UNDYING)) {
                            handleFeedback(context, MessageConstants.COMMAND_TOTEM_NOT_TOTEM, Component.text(key.asString()));
                            return;
                        }
                    }
                    NamespacedKey soundKey = context.getOrDefault("sound", null);
                    SoundData soundData = null;
                    if (soundKey != null) {
                        float volume = context.getOrDefault("volume", 1.0f);
                        float pitch = context.getOrDefault("pitch", 1.0f);
                        float minVolume = context.getOrDefault("min-volume", 1.0f);
                        float minPitch = context.getOrDefault("min-pitch", 1.0f);
                        soundData = SoundData.of(KeyUtils.namespacedKeyToKey(soundKey), SoundData.SoundValue.ranged(minVolume, volume), SoundData.SoundValue.ranged(minPitch, pitch));
                    }
                    boolean removeSound = context.flags().hasFlag("no-sound");
                    for (Player player : players) {
                        BukkitServerPlayer serverPlayer = BukkitAdaptor.adapt(player);
                        if (serverPlayer == null) continue;
                        Item item = buildableItem.get().buildItem(serverPlayer);
                        if (VersionHelper.isOrAbove1_21_2) {
                            item.setJavaComponent(DataComponentTypes.DEATH_PROTECTION, Map.of());
                        }
                        PlayerUtils.sendTotemAnimation(serverPlayer, item, soundData, removeSound);
                    }

                    if (players.size() == 1) {
                        handleFeedback(context, MessageConstants.COMMAND_TOTEM_SUCCESS_SINGLE, Component.text(namespacedKey.toString()), Component.text(players.iterator().next().getName()));
                    } else if (players.size() > 1) {
                        handleFeedback(context, MessageConstants.COMMAND_TOTEM_SUCCESS_MULTIPLE, Component.text(namespacedKey.toString()), Component.text(players.size()));
                    }
                });
    }

    @Override
    public String getFeatureID() {
        return "totem_animation";
    }

    private static final class TotemSoundPacketHolder {
        private static final Object PACKET = ClientboundSoundPacketProxy.INSTANCE.newInstance(
                HolderProxy.INSTANCE.direct(SoundEventsProxy.TOTEM_USE),
                SoundSourceProxy.MUSIC,
                0,
                Integer.MIN_VALUE,
                0,
                0,
                0,
                0
        );
    }
}
