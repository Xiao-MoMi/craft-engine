package net.momirealms.craftengine.bedrock.geyser.entity;

import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayer;
import org.geysermc.geyser.entity.type.Entity;
import org.geysermc.geyser.entity.type.living.ArmorStandEntity;
import org.geysermc.geyser.session.GeyserSession;
import org.geysermc.geyser.translator.protocol.PacketTranslator;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundSetEquipmentPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundSetPassengersPacket;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.concurrent.TimeUnit;

public final class GeyserCarrierMounts {
    private static final int MERGE_WINDOW_MS = 50;
    private PendingMount pending;
    private GeyserCarrierBackpack backpack;

    public boolean keepDirectEquipment(GeyserSession session, ClientboundSetEquipmentPacket packet) {
        return this.backpack != null && this.backpack.keepEquipment(session, packet);
    }

    public void translate(GeyserPlayer player, ClientboundSetPassengersPacket packet, PacketTranslator<ClientboundSetPassengersPacket> original) {
        GeyserSession session = player.session();
        Entity owner = session.getPlayerEntity();
        if (packet.getEntityId() != owner.getEntityId()) {
            if (this.backpack != null && this.backpack.tailId() == packet.getEntityId()) {
                if (this.backpack.keepTail(owner, packet.getPassengerIds())) {
                    return;
                }
                this.backpack = null;
            }
            if (owner.getPassengers().size() == 1
                    && owner.getPassengers().getFirst() instanceof GeyserAreaEffectCloud root
                    && packet.getPassengerIds().length == 1
                    && session.getEntityCache().getEntityByJavaId(packet.getPassengerIds()[0]) == null
                    && chainEnd(owner, root) instanceof GeyserAreaEffectCloud tail
                    && tail.getEntityId() == packet.getEntityId()) {
                // HMCCosmetics 先把尚未生成的盔甲架挂到本人云链末端，再发送普通模型和直挂关系。
                this.backpack = new GeyserCarrierBackpack(root, tail, packet.getPassengerIds()[0]);
            }
            original.translate(session, packet);
            return;
        }

        if (this.backpack != null) {
            if (this.backpack.keepMount(owner, packet.getPassengerIds())) {
                return;
            }
            if (!this.backpack.attach(session, packet.getPassengerIds())) {
                this.backpack = null;
            }
        }

        // 乘客包是完整快照。部分插件先把链尾直挂到本人，又在下一批包中恢复原链。
        ArmorStandEntity stand = directMount(owner, packet.getPassengerIds());
        if (stand == null) {
            this.pending = null;
            original.translate(session, packet);
            return;
        }
        if (this.pending != null && this.pending.stand == stand) {
            return;
        }
        this.pending = new PendingMount(player, stand, stand.getVehicle(), packet, original);
        session.scheduleInEventLoop(this.pending, MERGE_WINDOW_MS, TimeUnit.MILLISECONDS);
    }

    @Nullable
    private static ArmorStandEntity directMount(Entity owner, int[] passengers) {
        if (passengers.length != 1 || owner.getPassengers().size() != 1) {
            return null;
        }
        if (!(owner.getPassengers().getFirst() instanceof GeyserAreaEffectCloud root) || root.getEntityId() == passengers[0]) {
            return null;
        }
        if (chainEnd(owner, root) instanceof ArmorStandEntity stand && stand.getEntityId() == passengers[0]) {
            return stand;
        }
        return null;
    }

    @Nullable
    static Entity chainEnd(@Nullable Entity parent, GeyserAreaEffectCloud root) {
        Entity current = root;
        while (current instanceof GeyserAreaEffectCloud cloud) {
            if (!cloud.isZeroRadiusCarrier() || !cloud.isValid() || cloud.getVehicle() != parent) {
                return null;
            }
            List<Entity> children = cloud.getPassengers();
            if (children.isEmpty()) {
                return cloud;
            }
            if (children.size() != 1) {
                return null;
            }
            parent = cloud;
            current = children.getFirst();
        }
        return current.getVehicle() == parent ? current : null;
    }

    private record PendingMount(GeyserPlayer player, ArmorStandEntity stand, Entity vehicle, ClientboundSetPassengersPacket packet, PacketTranslator<ClientboundSetPassengersPacket> original) implements Runnable {
        @Override
        public void run() {
            GeyserCarrierMounts mounts = this.player.carrierMounts();
            if (mounts.pending != this) {
                return;
            }
            mounts.pending = null;
            GeyserSession session = this.player.session();
            if (!this.player.isClosed()
                    && session.getPlayerEntity().getEntityId() == this.packet.getEntityId()
                    && this.stand.isValid()
                    && session.getEntityCache().getEntityByJavaId(this.stand.getEntityId()) == this.stand
                    && (this.stand.getVehicle() == this.vehicle || this.stand.getVehicle() == null)) {
                this.original.translate(session, this.packet);
            }
        }
    }
}
