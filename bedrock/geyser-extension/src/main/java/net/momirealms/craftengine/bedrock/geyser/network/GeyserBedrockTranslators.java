package net.momirealms.craftengine.bedrock.geyser.network;

import net.momirealms.craftengine.bedrock.geyser.block.GeyserBlockPlacementHandler;
import net.momirealms.craftengine.bedrock.geyser.entity.model.GeyserNativeModels;
import net.momirealms.craftengine.bedrock.geyser.gui.GeyserContainerCloseHandler;
import net.momirealms.craftengine.bedrock.geyser.item.GeyserSelectedItemHandler;
import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayer;
import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayerManager;
import org.cloudburstmc.protocol.bedrock.packet.*;
import org.geysermc.geyser.inventory.AnvilContainer;
import org.geysermc.geyser.registry.PacketTranslatorRegistry;
import org.geysermc.geyser.translator.protocol.PacketTranslator;
import org.jetbrains.annotations.Nullable;

public final class GeyserBedrockTranslators extends GeyserTranslators<BedrockPacket> {

    public GeyserBedrockTranslators(GeyserPlayerManager players, PacketTranslatorRegistry<BedrockPacket> registry) {
        super(players, registry);
    }

    public void install() {
        this.intercept(MobEquipmentPacket.class, (player, packet, original) -> {
            GeyserSelectedItemHandler items = GeyserBedrockPackets.withReplacements(player);
            if (items != null) {
                items.restoreEquipment(packet);
            }
            original.translate(player.session(), packet);
        });
        this.intercept(ItemStackRequestPacket.class, (player, packet, original) -> {
            GeyserSelectedItemHandler items = anvilItems(player);
            if (items != null) {
                items.restoreStackRequests(packet);
            }
            original.translate(player.session(), packet);
        });
        this.intercept(FilterTextPacket.class, (player, packet, original) -> {
            GeyserSelectedItemHandler items = anvilItems(player);
            if (items != null) {
                items.restoreFilterText(packet);
            }
            original.translate(player.session(), packet);
        });
        this.intercept(InventoryTransactionPacket.class, GeyserBedrockTranslators::transaction);
        PacketTranslator<ContainerClosePacket> close = this.intercept(ContainerClosePacket.class, (player, packet, original) -> {
            GeyserContainerCloseHandler handler = player.containerClose();
            if (handler == null || !handler.defer(packet)) {
                original.translate(player.session(), packet);
            }
        });
        this.intercept(PlayerAuthInputPacket.class, (player, packet, original) -> {
            GeyserSelectedItemHandler items = player.inventoryItems();
            if (items != null) {
                items.restorePlayerInput(packet);
            }
            player.cameraDirection(packet.getCameraOrientation());
            original.translate(player.session(), packet);
            GeyserContainerCloseHandler handler = player.containerClose();
            if (handler != null) {
                ContainerClosePacket pending = handler.afterInput(packet);
                if (pending != null) {
                    close.translate(player.session(), pending);
                }
            }
        });
    }

    @Nullable
    private static GeyserSelectedItemHandler anvilItems(GeyserPlayer player) {
        return !player.tooltipStyles().isEmpty() && player.session().getOpenInventory() instanceof AnvilContainer ? player.inventoryItems() : null;
    }

    private static void transaction(GeyserPlayer player, InventoryTransactionPacket packet, PacketTranslator<InventoryTransactionPacket> original) {
        GeyserSelectedItemHandler items = GeyserBedrockPackets.withReplacements(player);
        if (items != null) {
            items.restoreTransaction(packet);
        }
        if (player.activeUse().suppress(packet)) {
            return;
        }
        GeyserBlockPlacementHandler placement = player.placement();
        if (placement != null && placement.suppress(packet)) {
            return;
        }
        GeyserNativeModels.Connection models = player.nativeModels();
        InventoryTransactionPacket translated = models == null ? packet : models.onTransaction(packet);
        if (translated != null) {
            original.translate(player.session(), translated);
        }
    }
}
