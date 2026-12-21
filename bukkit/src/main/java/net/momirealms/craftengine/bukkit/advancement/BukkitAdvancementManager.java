package net.momirealms.craftengine.bukkit.advancement;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.ComponentUtils;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.core.advancement.AbstractAdvancementManager;
import net.momirealms.craftengine.core.advancement.AdvancementType;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.config.lifecycle.LoadingStage;
import net.momirealms.craftengine.core.plugin.config.lifecycle.LoadingStages;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.minecraft.advancements.*;
import net.momirealms.craftengine.proxy.minecraft.advancements.triggers.CriterionProxy;
import net.momirealms.craftengine.proxy.minecraft.advancements.triggers.ImpossibleTriggerProxy;
import net.momirealms.craftengine.proxy.minecraft.network.chat.ComponentProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundUpdateAdvancementsPacketProxy;
import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class BukkitAdvancementManager extends AbstractAdvancementManager {
    private final BukkitCraftEngine plugin;
    private final AdvancementParser advancementParser;
    private final Map<Key, Object> advancements = new ConcurrentHashMap<>();

    public BukkitAdvancementManager(BukkitCraftEngine plugin) {
        super(plugin);
        this.plugin = plugin;
        this.advancementParser = new AdvancementParser();
    }

    @Override
    public void unload() {
        this.advancements.clear();
    }

    @Override
    public ConfigParser parser() {
        return this.advancementParser;
    }

    @Override
    public void runDelayedSyncTasks() {
    }

    @SuppressWarnings("unchecked")
    @Override
    public void sendToast(Player player, Item icon, Component message, AdvancementType type) {
        Object displayInfo;
        if (VersionHelper.isOrAbove26_1) {
            displayInfo = DisplayInfoProxy.INSTANCE.newInstance$new(
                    ItemStackUtils.toItemStackTemplate(icon),
                    ComponentUtils.adventureToMinecraft(message),  // title
                    ComponentProxy.INSTANCE.empty(), // description
                    Optional.empty(), // background
                    AdvancementTypeProxy.VALUES[type.ordinal()],
                    true, // show toast
                    false, // announce to chat
                    true // hidden
            );
        } else if (VersionHelper.isOrAbove1_20_3) {
            displayInfo = DisplayInfoProxy.INSTANCE.newInstance(
                    icon.minecraftItem(),
                    ComponentUtils.adventureToMinecraft(message),  // title
                    ComponentProxy.INSTANCE.empty(), // description
                    Optional.empty(), // background
                    AdvancementTypeProxy.VALUES[type.ordinal()],
                    true, // show toast
                    false, // announce to chat
                    true // hidden
            );
        } else {
            displayInfo = DisplayInfoProxy.INSTANCE.newInstance$legacy(
                    icon.minecraftItem(),
                    ComponentUtils.adventureToMinecraft(message),  // title
                    ComponentProxy.INSTANCE.empty(), // description
                    null, // background
                    AdvancementTypeProxy.VALUES[type.ordinal()],
                    true, // show toast
                    false, // announce to chat
                    true // hidden
            );
        }
        if (VersionHelper.isOrAbove1_20_2) {
            displayInfo = Optional.of(displayInfo);
        }
        Object identifier = KeyUtils.toIdentifier(Key.of("craftengine", "toast"));
        Object criterion;
        if (VersionHelper.isOrAbove1_20_2) {
            criterion = CriterionProxy.INSTANCE.newInstance(ImpossibleTriggerProxy.INSTANCE.newInstance(), ImpossibleTriggerProxy.TriggerInstanceProxy.INSTANCE.newInstance());
        } else {
            criterion = CriterionProxy.INSTANCE.newInstance(ImpossibleTriggerProxy.TriggerInstanceProxy.INSTANCE.newInstance());
        }
        Map<String, Object> criteria = Map.of("impossible", criterion);
        Object advancementProgress = AdvancementProgressProxy.INSTANCE.newInstance();
        Object advancement;
        if (VersionHelper.isOrAbove1_20_2) {
            Object advancementRequirements = VersionHelper.isOrAbove1_20_3 ?
                    AdvancementRequirementsProxy.INSTANCE.newInstance(List.of(List.of("impossible"))) :
                    AdvancementRequirementsProxy.INSTANCE.newInstance(new String[][]{{"impossible"}});
            advancement = AdvancementProxy.INSTANCE.newInstance(
                    Optional.empty(),
                    (Optional<Object>) displayInfo,
                    AdvancementRewardsProxy.EMPTY,
                    criteria,
                    advancementRequirements,
                    false
            );
            AdvancementProgressProxy.INSTANCE.update(advancementProgress, advancementRequirements);
            advancement = AdvancementHolderProxy.INSTANCE.newInstance(identifier, advancement);
        } else {
            advancement = AdvancementProxy.INSTANCE.newInstance(
                    identifier,
                    null, // parent
                    displayInfo,
                    AdvancementRewardsProxy.EMPTY,
                    criteria,
                    new String[][]{{"impossible"}},
                    false
            );
            AdvancementProgressProxy.INSTANCE.update(advancementProgress, criteria, new String[][]{{"impossible"}});
        }
        AdvancementProgressProxy.INSTANCE.grantProgress(advancementProgress, "impossible");
        Map<Object, Object> advancementsToGrant = new HashMap<>();
        advancementsToGrant.put(identifier, advancementProgress);
        Object grantPacket;
        Object removePacket;
        if (VersionHelper.isOrAbove26_3) {
            Object positioned = ClientboundUpdateAdvancementsPacketProxy.PositionedAdvancementProxy.INSTANCE.newInstance(advancement, 0, 0);
            grantPacket = ClientboundUpdateAdvancementsPacketProxy.INSTANCE.newInstance26_3(false, List.of(positioned), Set.of(), advancementsToGrant, true);
            removePacket = ClientboundUpdateAdvancementsPacketProxy.INSTANCE.newInstance26_3(false, List.of(), Set.of(identifier), Map.of(), true);
        } else if (VersionHelper.isOrAbove1_21_5) {
            grantPacket = ClientboundUpdateAdvancementsPacketProxy.INSTANCE.newInstance(false, List.of(advancement), Set.of(), advancementsToGrant, true);
            removePacket = ClientboundUpdateAdvancementsPacketProxy.INSTANCE.newInstance(false, List.of(), Set.of(identifier), Map.of(), true);
        } else {
            grantPacket = ClientboundUpdateAdvancementsPacketProxy.INSTANCE.newInstance(false, List.of(advancement), Set.of(), advancementsToGrant);
            removePacket = ClientboundUpdateAdvancementsPacketProxy.INSTANCE.newInstance(false, List.of(), Set.of(identifier), Map.of());
        }
        player.sendPackets(List.of(grantPacket, removePacket), false);
    }

    private final class AdvancementParser extends IdSectionConfigParser {
        private static final String[] CONFIG_SECTION_NAME = ConfigKeys.of("advancement(s)");

        @Override
        public Key type() {
            return Key.ce("advancement");
        }

        @Override
        public String[] sectionId() {
            return CONFIG_SECTION_NAME;
        }

        @Override
        public LoadingStage loadingStage() {
            return LoadingStages.ADVANCEMENT;
        }

        @Override
        public List<LoadingStage> dependencies() {
            return List.of(LoadingStages.ITEM, LoadingStages.BLOCK);
        }

        @Override
        public int count() {
            return BukkitAdvancementManager.this.advancements.size();
        }

        @Override
        public boolean async() {
            return Config.multiThreadedConfigLoad();
        }

        @Override
        protected void parseSection(@NotNull Pack pack, @NotNull Path path, @NotNull Key id, @NotNull ConfigSection section) {
        }
    }
}
