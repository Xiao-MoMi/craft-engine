package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.item.DataComponentTypes;
import net.momirealms.craftengine.bukkit.plugin.command.parser.NamespacedKeyParser;
import net.momirealms.craftengine.bukkit.plugin.command.parser.SelectorParser;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.bukkit.util.PlayerUtils;
import net.momirealms.craftengine.core.item.*;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CommandFlag;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.FlagKeys;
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

import java.util.Collection;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

public final class TotemAnimationCommand extends PlayerTargetCommand {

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
                .required("id", NamespacedKeyParser.INSTANCE, (context, input) -> VersionHelper.isOrAbove1_21_2
                        ? this.plugin().itemManager().cachedItemSuggestions() : this.plugin().itemManager().cachedTotemSuggestions())
                .optional("sound", NamespacedKeyParser.INSTANCE, (context, input) -> plugin().soundManager().cachedSoundSuggestions())
                .optional("volume", NumberParser.floatParser(0f))
                .optional("pitch", NumberParser.floatParser(0f, 2f))
                .optional("min-volume", NumberParser.floatParser(0f))
                .optional("min-pitch", NumberParser.floatParser(0f, 2f))
                .handler(context -> {
                    Collection<Player> players = context.get("players");
                    NamespacedKey namespacedKey = context.get("id");
                    Key key = KeyUtils.namespacedKeyToKey(namespacedKey);
                    BuildableItem buildableItem = this.plugin().itemManager().getBuildableItem(key).orElse(null);
                    if (buildableItem == null || (!VersionHelper.isOrAbove1_21_2 && !this.isTotem(buildableItem))) {
                        this.handleFailure(context, MessageConstants.COMMAND_TOTEM_NOT_TOTEM, Component.text(key.asString()));
                        return;
                    }
                    NamespacedKey soundKey = context.getOrDefault("sound", null);
                    SoundData soundData;
                    if (soundKey != null) {
                        float volume = context.getOrDefault("volume", 1.0f);
                        float pitch = context.getOrDefault("pitch", 1.0f);
                        float minVolume = context.getOrDefault("min-volume", 1.0f);
                        float minPitch = context.getOrDefault("min-pitch", 1.0f);
                        soundData = SoundData.of(KeyUtils.namespacedKeyToKey(soundKey), SoundData.SoundValue.ranged(minVolume, volume), SoundData.SoundValue.ranged(minPitch, pitch));
                    } else {
                        soundData = null;
                    }
                    boolean removeSound = context.flags().hasFlag("no-sound");
                    this.applyToPlayers(context, players, player -> {
                        Item item = buildableItem.buildItem(player);
                        if (item == null || item.isEmpty()) {
                            return CompletableFuture.completedFuture(Outcome.FAILED);
                        }
                        if (VersionHelper.isOrAbove1_21_2) {
                            item.setJavaComponent(DataComponentTypes.DEATH_PROTECTION, Map.of());
                        }
                        PlayerUtils.sendTotemAnimation(player, item, soundData, removeSound);
                        return CompletableFuture.completedFuture(Outcome.SUCCESS);
                    }, target -> this.handleFeedback(context, players.size() == 1 ? MessageConstants.COMMAND_TOTEM_SUCCESS_SINGLE : MessageConstants.COMMAND_TOTEM_SUCCESS_MULTIPLE, Component.text(key.asString()), target));
                });
    }

    private boolean isTotem(BuildableItem item) {
        if (item instanceof ItemDefinition definition) {
            return definition.material().equals(ItemKeys.TOTEM_OF_UNDYING);
        }
        Item built = item.buildItem(ItemBuildContext.empty());
        return built != null && built.vanillaId().equals(ItemKeys.TOTEM_OF_UNDYING);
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
