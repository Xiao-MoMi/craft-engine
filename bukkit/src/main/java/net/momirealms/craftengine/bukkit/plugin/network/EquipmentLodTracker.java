package net.momirealms.craftengine.bukkit.plugin.network;

import ca.spottedleaf.concurrentutil.map.concurrent.ints.ConcurrentChainedInt2ObjectHashTable;
import com.mojang.datafixers.util.Pair;
import net.momirealms.craftengine.bukkit.item.BukkitItemManager;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.ItemDefinition;
import net.momirealms.craftengine.core.item.network.ItemPacketSource;
import net.momirealms.craftengine.core.item.setting.ItemSettings;
import net.momirealms.craftengine.core.item.setting.value.EquipmentData;
import net.momirealms.craftengine.core.item.setting.value.EquipmentFallback;
import net.momirealms.craftengine.core.plugin.network.PacketPosition;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundSetEquipmentPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EquipmentSlotProxy;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class EquipmentLodTracker {
    private final Player player;
    private final ConcurrentChainedInt2ObjectHashTable<EntityState> entities = new ConcurrentChainedInt2ObjectHashTable<>();
    private final Set<EntityState> equipped = ConcurrentHashMap.newKeySet();
    private volatile PacketPosition viewerPosition;

    public EquipmentLodTracker(BukkitServerPlayer player) {
        this.player = player;
    }

    private static double thresholdSquared(double distance, boolean wasFar) {
        double threshold = wasFar ? distance * 0.9 : distance;
        return threshold * threshold;
    }

    public void add(int entityId, PacketPosition position) {
        if (entityId != this.player.entityId()) {
            this.untrack(this.entities.put(entityId, new EntityState(entityId, position)));
        }
    }

    public void remove(int entityId) {
        this.untrack(this.entities.remove(entityId));
    }

    private void untrack(EntityState state) {
        if (state != null && state.slots != null) {
            this.equipped.remove(state);
        }
    }

    public void clear() {
        this.entities.clear();
        this.equipped.clear();
        this.viewerPosition = null;
    }

    public void move(int entityId, short dx, short dy, short dz) {
        if (dx == 0 && dy == 0 && dz == 0) {
            return;
        }
        EntityState state = this.entities.get(entityId);
        if (state != null) {
            state.position = state.position.move(dx, dy, dz);
        }
    }

    public void position(int entityId, PacketPosition position, int relatives) {
        EntityState state = this.entities.get(entityId);
        if (state != null) {
            state.position = relatives == 0 ? position : state.position.resolve(position, relatives);
        }
    }

    public Optional<Item> equipment(int entityId, int slot, Item original) {
        EntityState state = this.entities.get(entityId);
        if (state == null) {
            return BukkitItemManager.instance().s2c(original, this.player, ItemPacketSource.SET_EQUIPMENT);
        }
        ItemDefinition definition = original.getDefinitionOrNull();
        ItemSettings settings = definition == null ? null : definition.settings();
        // Conversion may set the slot-specific asset on the original stack. Keep the unmodified item for resends.
        Item snapshot = settings != null && settings.hasEquipmentLod() ? original.copy() : null;
        Optional<Item> conversion = BukkitItemManager.instance().s2c(original, this.player, ItemPacketSource.SET_EQUIPMENT);
        Item converted = conversion.orElse(original);
        EquipmentData equipment = snapshot == null ? null : converted.equippable().orElse(null);
        EquipmentFallback fallback = equipment == null ? null : settings.resolveEquipmentFallback(equipment);
        if (fallback == null) {
            this.clearSlot(state, slot);
            return conversion;
        }
        PacketPosition viewer = this.viewerPosition;
        SlotState[] slots = state.slots;
        SlotState previous = slots == null ? null : slots[slot];
        boolean far = viewer != null && viewer.distanceSquared(state.position) >= thresholdSquared(fallback.distance(), previous != null && previous.far);
        if (far) {
            converted = converted.copy();
            equipment.setAssetId(fallback.assetId());
            converted.equippable(equipment);
        }
        // The network thread publishes a complete slot snapshot for the asynchronous distance check.
        SlotState[] updated = slots == null ? new SlotState[EquipmentSlotProxy.VALUES.length] : slots.clone();
        updated[slot] = new SlotState(snapshot, thresholdSquared(fallback.distance(), far), far);
        state.slots = updated;
        if (slots == null) {
            this.equipped.add(state);
        }
        return far ? Optional.of(converted) : conversion;
    }

    private void clearSlot(EntityState state, int slot) {
        SlotState[] slots = state.slots;
        if (slots == null || slots[slot] == null) {
            return;
        }
        for (int i = 0; i < slots.length; i++) {
            if (i != slot && slots[i] != null) {
                SlotState[] updated = slots.clone();
                updated[slot] = null;
                state.slots = updated;
                return;
            }
        }
        state.slots = null;
        this.equipped.remove(state);
    }

    public void asyncTick(double x, double y, double z) {
        PacketPosition viewer = this.viewerPosition;
        if (viewer == null || viewer.x() != x || viewer.y() != y || viewer.z() != z) {
            viewer = new PacketPosition(x, y, z);
        }
        this.asyncTick(viewer);
    }

    public void asyncTick(PacketPosition viewer) {
        this.viewerPosition = viewer;
        if (this.equipped.isEmpty()) {
            return;
        }
        for (EntityState state : this.equipped) {
            SlotState[] slots = state.slots;
            if (slots == null) {
                continue;
            }
            double distanceSquared = viewer.distanceSquared(state.position);
            List<Pair<Object, Object>> changes = null;
            for (int slot = 0; slot < slots.length; slot++) {
                SlotState current = slots[slot];
                if (current == null || !current.shouldSwitch(distanceSquared)) {
                    continue;
                }
                if (changes == null) {
                    changes = new ArrayList<>(slots.length);
                }
                changes.add(Pair.of(EquipmentSlotProxy.VALUES[slot], current.original.copy().minecraftItem()));
            }
            if (changes != null && state.slots == slots && this.entities.get(state.entityId) == state) {
                this.player.sendPacket(ClientboundSetEquipmentPacketProxy.INSTANCE.newInstance(state.entityId, changes), true);
            }
        }
    }

    private static final class EntityState {
        private final int entityId;
        private volatile PacketPosition position;
        private volatile SlotState[] slots;

        private EntityState(int entityId, PacketPosition position) {
            this.entityId = entityId;
            this.position = position;
        }
    }

    private record SlotState(Item original, double thresholdSquared, boolean far) {
        private boolean shouldSwitch(double distanceSquared) {
            return this.far ? distanceSquared < this.thresholdSquared : distanceSquared >= this.thresholdSquared;
        }
    }
}
