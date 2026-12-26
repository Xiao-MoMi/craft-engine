package net.momirealms.craftengine.bedrock.geyser.entity;

import org.cloudburstmc.protocol.bedrock.data.entity.EntityFlag;
import org.geysermc.geyser.entity.type.Entity;
import org.geysermc.geyser.entity.type.living.ArmorStandEntity;
import org.geysermc.geyser.inventory.GeyserItemStack;
import org.geysermc.geyser.session.GeyserSession;
import org.geysermc.mcprotocollib.protocol.data.game.entity.EquipmentSlot;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.Equipment;
import org.geysermc.mcprotocollib.protocol.data.game.item.ItemStack;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponentType;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponentTypes;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponents;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundSetEquipmentPacket;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

final class GeyserCarrierBackpack {
    private final GeyserAreaEffectCloud root;
    private final GeyserAreaEffectCloud tail;
    private final int standId;
    private ItemStack raisedItem;
    private ArmorStandEntity stand;

    GeyserCarrierBackpack(GeyserAreaEffectCloud root, GeyserAreaEffectCloud tail, int standId) {
        this.root = root;
        this.tail = tail;
        this.standId = standId;
    }

    int tailId() {
        return this.tail.getEntityId();
    }

    boolean attach(GeyserSession session, int[] passengers) {
        if (this.stand != null
                || this.raisedItem == null
                || passengers.length != 1
                || passengers[0] != this.standId
                || GeyserCarrierMounts.chainEnd(session.getPlayerEntity(), this.root) != this.tail
                || !(session.getEntityCache().getEntityByJavaId(this.standId) instanceof ArmorStandEntity target)
                || !target.isValid()
                || !target.isMarker()
                || !target.getFlag(EntityFlag.INVISIBLE)) {
            return false;
        }
        GeyserItemStack direct = target.getItemInSlot(EquipmentSlot.HELMET);
        if (direct.isEmpty() || this.isRaisedModel(direct.getJavaId(), direct.getComponents())) {
            return false;
        }
        this.stand = target;
        return true;
    }

    boolean keepMount(Entity owner, int[] passengers) {
        return passengers.length == 1
                && (passengers[0] == this.standId || passengers[0] == this.root.getEntityId())
                && this.isMounted(owner);
    }

    boolean keepTail(Entity owner, int[] passengers) {
        return passengers.length == 1
                && passengers[0] == this.standId
                && this.isMounted(owner);
    }

    boolean keepEquipment(GeyserSession session, ClientboundSetEquipmentPacket packet) {
        if (packet.getEntityId() != this.standId) {
            return false;
        }
        Equipment[] equipment = packet.getEquipment();
        if (equipment.length != 1 || equipment[0].getSlot() != EquipmentSlot.HELMET) {
            return false;
        }
        ItemStack item = equipment[0].getItem();
        if (item == null || item.getAmount() <= 0 || item.getId() == 0) {
            return false;
        }
        Entity entity = session.getEntityCache().getEntityByJavaId(this.standId);
        if (this.stand == null) {
            if (entity == null) {
                this.raisedItem = item;
            }
            return false;
        }
        return entity == this.stand
                && this.isMounted(session.getPlayerEntity())
                && this.isRaisedModel(item.getId(), item.getDataComponentsPatch());
    }

    private boolean isMounted(Entity owner) {
        return this.stand != null
                && this.stand.isValid()
                && this.stand.getVehicle() == owner
                && owner.getPassengers().size() == 1
                && owner.getPassengers().getFirst() == this.stand
                && !this.stand.getItemInSlot(EquipmentSlot.HELMET).isEmpty()
                && GeyserCarrierMounts.chainEnd(null, this.root) == this.tail;
    }

    private boolean isRaisedModel(int id, @Nullable DataComponents components) {
        if (id != this.raisedItem.getId()) {
            return false;
        }
        DataComponents raised = this.raisedItem.getDataComponentsPatch();
        return sameComponent(raised, components, DataComponentTypes.ITEM_MODEL) && sameComponent(raised, components, DataComponentTypes.CUSTOM_MODEL_DATA);
    }

    private static boolean sameComponent(@Nullable DataComponents first, @Nullable DataComponents second, DataComponentType<?> type) {
        return Objects.equals(first == null ? null : first.get(type), second == null ? null : second.get(type));
    }
}
