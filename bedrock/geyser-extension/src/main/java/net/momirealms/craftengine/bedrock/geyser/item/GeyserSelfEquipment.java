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
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundLoginPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundSetEquipmentPacket;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

public final class GeyserSelfEquipment {
    private static final int ARMOR_START = 5;
    private static final int OFFHAND = 45;
    private static final int OFFHAND_INDEX = 4;

    private final GeyserSession session;
    private final EquipmentView[] overrides = new EquipmentView[OFFHAND_INDEX + 1];

    public GeyserSelfEquipment(GeyserSession session) {
        this.session = session;
    }

    public static void install(GeyserJavaPackets packets) {
        packets.intercept(ClientboundLoginPacket.class, (player, packet, original) -> {
            Arrays.fill(player.selfEquipment().overrides, null);
            original.translate(player.session(), packet);
        });
        packets.intercept(ClientboundSetEquipmentPacket.class, (player, packet, original) -> {
            GeyserSession session = player.session();
            if (player.carrierMounts().keepDirectEquipment(session, packet)) {
                return;
            }
            original.translate(session, packet);
            if (packet.getEntityId() == session.getPlayerEntity().getEntityId()) {
                for (Equipment equipment : packet.getEquipment()) {
                    player.selfEquipment().sync(equipment.getSlot());
                }
            }
        });
    }

    public void onInventoryContent(InventoryContentPacket packet) {
        int container = packet.getContainerId();
        if (container != ContainerId.ARMOR && container != ContainerId.OFFHAND) {
            return;
        }
        List<ItemData> contents = packet.getContents();
        int size = Math.min(contents.size(), container == ContainerId.ARMOR ? OFFHAND_INDEX : 1);
        List<ItemData> updated = null;
        for (int slot = 0; slot < size; slot++) {
            int index = container == ContainerId.ARMOR ? slot : OFFHAND_INDEX;
            ItemData item = contents.get(slot);
            ItemData display = this.display(index, item);
            if (display != item) {
                if (updated == null) {
                    updated = new ArrayList<>(contents);
                }
                updated.set(slot, display);
            }
        }
        if (updated != null) {
            packet.setContents(updated);
        }
    }

    public void onInventorySlot(InventorySlotPacket packet) {
        int slot = packet.getSlot();
        if (packet.getContainerId() == ContainerId.ARMOR && slot >= 0 && slot < OFFHAND_INDEX) {
            packet.setItem(this.display(slot, packet.getItem()));
        } else if (packet.getContainerId() == ContainerId.OFFHAND && slot == 0) {
            packet.setItem(this.display(OFFHAND_INDEX, packet.getItem()));
        }
    }

    private GeyserItemStack actual(int index) {
        return this.session.getPlayerInventory().getItem(index == OFFHAND_INDEX ? OFFHAND : ARMOR_START + index);
    }

    private ItemData display(int index, ItemData item) {
        EquipmentView view = this.overrides[index];
        if (view == null) {
            return item;
        }
        // Geyser 本地刷新也会发送真实装备，只有真实槽位发生变化才撤销该槽的覆盖。
        if (!view.isCurrent(this.actual(index))) {
            this.overrides[index] = null;
            return item;
        }
        return view.item;
    }

    private void sync(EquipmentSlot slot) {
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
        GeyserItemStack shown = this.session.getPlayerEntity().getItemInSlot(slot);
        GeyserItemStack actual = this.actual(index);
        EquipmentView previous = this.overrides[index];
        if (previous != null
                && previous.isCurrent(actual)
                && matches(shown, previous.shown)) {
            return;
        }

        // 仅改变客户端显示，保留真实槽位的网络 ID，不把虚拟物品写回 Geyser 背包。
        boolean restore = matches(shown, actual);
        if (restore && previous == null) {
            return;
        }
        ItemData item = restore ? actual.getItemData(this.session) : ItemTranslator.translateToBedrock(this.session, shown);
        if (!restore
                && !shown.isEmpty()
                && !actual.isEmpty()) {
            item = item.toBuilder().netId(actual.getNetId()).usingNetId(true).build();
        }
        if (slot == EquipmentSlot.CHESTPLATE) {
            item = GliderUtils.toBedrockChest(this.session, shown, item);
        }
        this.overrides[index] = restore ? null : new EquipmentView(shown, actual.copy(), item);
        if (slot == EquipmentSlot.OFF_HAND) {
            InventoryContentPacket packet = new InventoryContentPacket();
            packet.setContainerId(ContainerId.OFFHAND);
            packet.setContents(List.of(item));
            this.session.sendUpstreamPacket(packet);
        } else {
            InventorySlotPacket packet = new InventorySlotPacket();
            packet.setContainerId(ContainerId.ARMOR);
            packet.setSlot(index);
            packet.setItem(item);
            this.session.sendUpstreamPacket(packet);
        }
    }

    private static boolean matches(GeyserItemStack first, GeyserItemStack second) {
        return first == second
                || (first.getJavaId() == second.getJavaId()
                && first.getAmount() == second.getAmount()
                && Objects.equals(first.getComponents(), second.getComponents()));
    }

    private record EquipmentView(GeyserItemStack shown, GeyserItemStack actual, ItemData item) {
        private boolean isCurrent(GeyserItemStack stack) {
            return this.actual.getNetId() == stack.getNetId() && matches(this.actual, stack);
        }
    }
}
