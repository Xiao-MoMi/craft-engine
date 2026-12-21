package net.momirealms.craftengine.bedrock.geyser.network;

import net.momirealms.craftengine.bedrock.geyser.entity.model.GeyserNativeModels;
import net.momirealms.craftengine.bedrock.geyser.item.GeyserCreativeInventory;
import net.momirealms.craftengine.bedrock.geyser.item.GeyserHeldDye;
import net.momirealms.craftengine.bedrock.geyser.item.GeyserSelectedItemHandler;
import net.momirealms.craftengine.bedrock.geyser.item.component.GeyserItemComponentPatcher;
import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayer;
import net.momirealms.craftengine.bedrock.geyser.scoreboard.SidebarSession;
import net.momirealms.craftengine.bedrock.geyser.title.TitleSession;
import org.cloudburstmc.protocol.bedrock.netty.BedrockPacketWrapper;
import org.cloudburstmc.protocol.bedrock.packet.*;
import org.jetbrains.annotations.Nullable;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

public final class GeyserBedrockPackets {
    private final Map<Class<?>, Handler> handlers = new IdentityHashMap<>();

    public GeyserBedrockPackets(boolean useJavaSidebar) {
        this.on(ResourcePackStackPacket.class, bind(Function.identity(), (player, event) -> player.trackClientPack(event.packet())));
        this.on(CreativeContentPacket.class, bind(GeyserPlayer::creativeInventory, GeyserCreativeInventory::onCreativeContent));
        this.on(SetTitlePacket.class, bind(GeyserPlayer::titleSession, TitleSession::onTitle));
        if (useJavaSidebar) {
            this.on(SetDisplayObjectivePacket.class, bind(GeyserPlayer::sidebar, SidebarSession::onDisplay));
            this.on(SetScorePacket.class, bind(GeyserPlayer::sidebar, SidebarSession::onScores));
            this.on(RemoveObjectivePacket.class, bind(GeyserPlayer::sidebar, SidebarSession::onRemove));
        }
        Binding<?, InventoryContentPacket> elytraContents = bind(GeyserPlayer::elytra, (elytra, event) -> elytra.onInventoryContent(event.packet()));
        Binding<?, InventoryContentPacket> dyeContents = bind(GeyserPlayer::heldDye, (dye, event) -> dye.onInventoryContent(event.packet()));
        this.on(InventoryContentPacket.class, elytraContents, bind(GeyserPlayer::inventoryItems, GeyserSelectedItemHandler::onInventoryContent), dyeContents);
        Binding<?, InventorySlotPacket> elytraSlot = bind(GeyserPlayer::elytra, (elytra, event) -> elytra.onInventorySlot(event.packet()));
        Binding<?, InventorySlotPacket> dyeSlot = bind(GeyserPlayer::heldDye, (dye, event) -> dye.onInventorySlot(event.packet()));
        this.on(InventorySlotPacket.class, elytraSlot, bind(GeyserPlayer::inventoryItems, GeyserSelectedItemHandler::onInventorySlot), dyeSlot);
        Binding<?, MobArmorEquipmentPacket> elytraArmor = bind(GeyserPlayer::elytra, (elytra, event) -> elytra.queue(event.packet().getRuntimeEntityId(), false));
        Binding<?, MobArmorEquipmentPacket> dyeArmor = bind(GeyserPlayer::heldDye, (dye, event) -> dye.queueHead(event.packet().getRuntimeEntityId()));
        this.on(MobArmorEquipmentPacket.class, elytraArmor, bind(GeyserPlayer::selectedItems, GeyserSelectedItemHandler::onArmorEquipment), dyeArmor);
        this.on(MobEquipmentPacket.class, bind(GeyserPlayer::selectedItems, GeyserSelectedItemHandler::onEquipment), bind(GeyserPlayer::heldDye, GeyserHeldDye::onEquipment));
        Binding<?, AddPlayerPacket> elytraPlayer = bind(GeyserPlayer::elytra, (elytra, event) -> elytra.queue(event.packet().getRuntimeEntityId(), true));
        this.on(AddPlayerPacket.class, elytraPlayer, bind(GeyserPlayer::selectedItems, GeyserSelectedItemHandler::onAddPlayer), bind(GeyserPlayer::heldDye, GeyserHeldDye::onAddPlayer));
        Binding<?, ItemStackResponsePacket> refresh = bind(GeyserBedrockPackets::withReplacements, GeyserSelectedItemHandler::onStackResponse);
        this.on(ItemStackResponsePacket.class, refresh, bind(GeyserPlayer::heldDye, (dye, event) -> dye.queueHands()));
        this.on(PlayerHotbarPacket.class, bind(GeyserPlayer::heldDye, (dye, event) -> dye.onHotbar(event.packet())));
        Binding<?, RespawnPacket> elytraRespawn = bind(GeyserPlayer::elytra, (elytra, event) -> elytra.onRespawn(event.packet()));
        Binding<?, RespawnPacket> dyeRespawn = bind(GeyserPlayer::heldDye, (dye, event) -> dye.onRespawn(event.packet()));
        this.on(RespawnPacket.class, elytraRespawn, bind(GeyserPlayer::activeUse, (use, event) -> use.reset()), dyeRespawn);
        this.on(SetEntityDataPacket.class, bind(GeyserBedrockPackets::withModelAnchors, GeyserNativeModels.Connection::onEntityData));
        Binding<?, RemoveEntityPacket> removeDye = bind(GeyserPlayer::heldDye, (dye, event) -> dye.remove(event.packet().getUniqueEntityId()));
        Binding<?, RemoveEntityPacket> removeElytra = bind(GeyserPlayer::elytra, (elytra, event) -> elytra.remove(event.packet().getUniqueEntityId()));
        this.on(RemoveEntityPacket.class, bind(GeyserBedrockPackets::withModelAnchors, GeyserNativeModels.Connection::onRemoveEntity), removeDye, removeElytra);
        this.on(ItemComponentPacket.class, bind(GeyserPlayer::componentPatcher, GeyserItemComponentPatcher::patch));
        this.on(CraftingDataPacket.class, bind(GeyserPlayer::componentPatcher, GeyserItemComponentPatcher::patchRecipes));
        this.on(AddEntityPacket.class, bind(GeyserPlayer::nativeModels, GeyserNativeModels.Connection::onAddEntity));
        this.on(
                ChangeDimensionPacket.class,
                bind(GeyserPlayer::nativeModels, (models, event) -> models.clear()),
                bind(GeyserPlayer::heldDye, (dye, event) -> dye.clear()),
                bind(GeyserPlayer::displayOwners, (owners, event) -> owners.clear()),
                bind(GeyserPlayer::activeUse, (use, event) -> use.reset()),
                bind(GeyserPlayer::titleSession, TitleSession::onDimensionChange)
        );
    }

    @Nullable
    GeyserPacketEvent<?> event(Object message, Consumer<BedrockPacket> writer) {
        if (message instanceof BedrockPacketWrapper wrapper) {
            Handler handler = this.handlers.get(wrapper.getPacket().getClass());
            if (handler != null) {
                return handler.create(wrapper, writer);
            }
        }
        return null;
    }

    @Nullable
    static GeyserSelectedItemHandler withReplacements(GeyserPlayer player) {
        GeyserSelectedItemHandler items = player.inventoryItems();
        return items != null && (player.items() != null || items.hasReplacements()) ? items : null;
    }

    private static GeyserNativeModels.Connection withModelAnchors(GeyserPlayer player) {
        GeyserNativeModels.Connection models = player.nativeModels();
        return models != null && models.hasModelAnchors() ? models : null;
    }

    private static <S, T extends BedrockPacket> Binding<S, T> bind(Function<GeyserPlayer, S> state, BiConsumer<S, GeyserPacketEvent<T>> handler) {
        return new Binding<>(state, handler);
    }

    @SafeVarargs
    private <T extends BedrockPacket> void on(Class<T> type, Binding<?, T>... bindings) {
        BiConsumer<GeyserPlayer, GeyserPacketEvent<T>> dispatch = (player, event) -> {
            for (Binding<?, T> binding : bindings) {
                binding.dispatch(player, event);
                if (event.isCancelled()) {
                    break;
                }
            }
        };
        this.handlers.put(type, (wrapper, writer) -> new GeyserPacketEvent<>(wrapper, type, dispatch, writer));
    }

    private record Binding<S, T extends BedrockPacket>(Function<GeyserPlayer, S> state, BiConsumer<S, GeyserPacketEvent<T>> handler) {
        void dispatch(GeyserPlayer player, GeyserPacketEvent<T> event) {
            S target = this.state.apply(player);
            if (target != null) {
                this.handler.accept(target, event);
            }
        }
    }

    @FunctionalInterface
    private interface Handler {
        GeyserPacketEvent<?> create(BedrockPacketWrapper wrapper, Consumer<BedrockPacket> writer);
    }
}
