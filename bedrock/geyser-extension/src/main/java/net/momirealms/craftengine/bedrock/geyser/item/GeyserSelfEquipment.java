package net.momirealms.craftengine.bedrock.geyser.item;

import net.momirealms.craftengine.bedrock.geyser.network.GeyserJavaPackets;
import org.cloudburstmc.protocol.bedrock.data.inventory.ContainerId;
import org.cloudburstmc.protocol.bedrock.data.inventory.ItemData;
import org.cloudburstmc.protocol.bedrock.packet.InventoryContentPacket;
import org.cloudburstmc.protocol.bedrock.packet.InventorySlotPacket;
import org.geysermc.geyser.inventory.GeyserItemStack;
import org.geysermc.geyser.session.GeyserSession;
import org.geysermc.geyser.translator.item.ItemTranslator;
import org.geysermc.geyser.util.GliderUtils;
import org.geysermc.mcprotocollib.protocol.data.game.entity.EquipmentSlot;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.Equipment;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundSetEquipmentPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.inventory.ClientboundContainerSetContentPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.inventory.ClientboundContainerSetSlotPacket;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

public final class GeyserSelfEquipment {
    private static final int ARMOR_START = 5;
    private static final int OFFHAND = 45;
    private static final int OFFHAND_INDEX = 4;

    private final GeyserItemStack[] overrides = new GeyserItemStack[5];

    public static void install(GeyserJavaPackets packets) {
        packets.intercept(ClientboundSetEquipmentPacket.class, (player, packet, original) -> {
            GeyserSession session = player.session();
            original.translate(session, packet);
            if (packet.getEntityId() == session.getPlayerEntity().getEntityId()) {
                for (Equipment equipment : packet.getEquipment()) {
                    player.selfEquipment().sync(session, equipment.getSlot());
                }
            }
        });
        // 背包同步会覆盖客户端的虚拟装备，下一次收到相同的装备包时需要重新判断。
        packets.intercept(ClientboundContainerSetContentPacket.class, (player, packet, original) -> {
            original.translate(player.session(), packet);
            if (packet.getContainerId() == 0) {
                Arrays.fill(player.selfEquipment().overrides, null);
            }
        });
        packets.intercept(ClientboundContainerSetSlotPacket.class, (player, packet, original) -> {
            original.translate(player.session(), packet);
            if (packet.getContainerId() == 0) {
                int slot = packet.getSlot();
                if (slot == OFFHAND) {
                    player.selfEquipment().overrides[OFFHAND_INDEX] = null;
                } else if (slot >= ARMOR_START && slot < ARMOR_START + OFFHAND_INDEX) {
                    player.selfEquipment().overrides[slot - ARMOR_START] = null;
                }
            }
        });
    }

    private void sync(GeyserSession session, EquipmentSlot slot) {
        int index = switch (slot) {
            case HELMET -> 0;
            case CHESTPLATE -> 1;
            case LEGGINGS -> 2;
            case BOOTS -> 3;
            case OFF_HAND -> OFFHAND_INDEX;
            default -> -1;
        };
        if (index < 0) {
            return;
        }
        GeyserItemStack shown = session.getPlayerEntity().getItemInSlot(slot);
        GeyserItemStack actual = session.getPlayerInventory().getItem(index == OFFHAND_INDEX ? OFFHAND : ARMOR_START + index);
        GeyserItemStack previous = this.overrides[index];
        if (matches(shown, previous == null ? actual : previous)) {
            return;
        }

        // 仅改变客户端显示，保留真实槽位的网络 ID，不把虚拟物品写回 Geyser 背包。
        boolean restore = previous != null && matches(shown, actual);
        ItemData item = restore ? actual.getItemData(session) : ItemTranslator.translateToBedrock(session, shown);
        if (!restore
                && !shown.isEmpty()
                && !actual.isEmpty()) {
            item = item.toBuilder().netId(actual.getNetId()).usingNetId(true).build();
        }
        if (slot == EquipmentSlot.CHESTPLATE) {
            item = GliderUtils.toBedrockChest(session, shown, item);
        }
        if (slot == EquipmentSlot.OFF_HAND) {
            InventoryContentPacket packet = new InventoryContentPacket();
            packet.setContainerId(ContainerId.OFFHAND);
            packet.setContents(List.of(item));
            session.sendUpstreamPacket(packet);
        } else {
            InventorySlotPacket packet = new InventorySlotPacket();
            packet.setContainerId(ContainerId.ARMOR);
            packet.setSlot(index);
            packet.setItem(item);
            session.sendUpstreamPacket(packet);
        }
        this.overrides[index] = restore ? null : shown;
    }

    private static boolean matches(GeyserItemStack first, GeyserItemStack second) {
        return first == second
                || (first.getJavaId() == second.getJavaId()
                && first.getAmount() == second.getAmount()
                && Objects.equals(first.getComponents(), second.getComponents()));
    }
}
