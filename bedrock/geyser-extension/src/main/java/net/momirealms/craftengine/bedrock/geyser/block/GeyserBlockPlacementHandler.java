package net.momirealms.craftengine.bedrock.geyser.block;

import org.cloudburstmc.protocol.bedrock.data.inventory.HandSlot;
import org.cloudburstmc.protocol.bedrock.data.inventory.ItemData;
import org.cloudburstmc.protocol.bedrock.data.inventory.transaction.InventoryTransactionType;
import org.cloudburstmc.protocol.bedrock.data.inventory.transaction.ItemUseTransaction.TriggerType;
import org.cloudburstmc.protocol.bedrock.packet.InventoryTransactionPacket;
import org.geysermc.geyser.session.GeyserSession;

import java.util.Set;

public final class GeyserBlockPlacementHandler {
    private static final long REPEAT_INTERVAL_NANOS = 110_000_000L;
    private final GeyserSession session;
    private final Set<String> blockItems;
    private HandSlot lastPlacementHand;
    private int lastPlacementSlot;
    private boolean lastPlacementWasSingle;
    private long lastPlacement;

    GeyserBlockPlacementHandler(GeyserSession session, Set<String> blockItems) {
        this.session = session;
        this.blockItems = blockItems;
    }

    public boolean suppress(InventoryTransactionPacket packet) {
        if (packet.getTransactionType() != InventoryTransactionType.ITEM_USE || packet.getActionType() != 0) {
            return false;
        }
        return this.suppressUseOnBlock(packet, System.nanoTime());
    }

    boolean suppressUseOnBlock(InventoryTransactionPacket packet, long now) {
        boolean repeat = packet.getTriggerType() == TriggerType.SIMULATION_TICK && this.lastPlacementHand != null && now - this.lastPlacement < REPEAT_INTERVAL_NANOS;
        ItemData item = packet.getItemInHand();
        boolean empty = item == null || item.isNull();
        if (empty || !this.blockItems.contains(item.getDefinition().getIdentifier())) {
            // 最后一件放完后，自动连点可能已经变成对新方块的空手交互。
            if (empty && repeat && this.lastPlacementWasSingle && packet.getHand() == this.lastPlacementHand && packet.getHotbarSlot() == this.lastPlacementSlot) {
                return true;
            }
            this.lastPlacementWasSingle = false;
            return false;
        }
        if (repeat) {
            this.session.getPlayerInventoryHolder().updateSlot(this.session.getPlayerInventory().getOffsetForHotbar(packet.getHotbarSlot()));
            return true;
        }
        this.lastPlacementHand = packet.getHand();
        this.lastPlacementSlot = packet.getHotbarSlot();
        this.lastPlacementWasSingle = item.getCount() == 1;
        this.lastPlacement = now;
        return false;
    }
}
