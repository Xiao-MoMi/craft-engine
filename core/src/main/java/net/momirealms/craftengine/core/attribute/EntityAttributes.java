package net.momirealms.craftengine.core.attribute;

import com.google.common.collect.ImmutableMap;
import net.momirealms.craftengine.core.attribute.vanilla.VanillaAttributeInstance;
import net.momirealms.craftengine.core.entity.LivingEntity;
import net.momirealms.craftengine.core.entity.LivingEntityHolder;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.sparrow.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

import java.util.BitSet;
import java.util.List;

public final class EntityAttributes implements AttributeGetter {
    private static final AttributeInstance[] EMPTY_INSTANCES = new AttributeInstance[0];

    private final LivingEntityHolder holder;
    private final AttributeInstance[] instances;
    private final AttributeInstance[] syncInstances;
    private final ImmutableMap<Key, AttributeInstance> instancesById;
    @Nullable
    private final BitSet dirtySyncInstances;
    private final BitSet scheduledInstances;
    @Nullable
    private final VanillaAttributeInstance maxHealth;
    @Nullable
    private PlayerHealthSnapshot transferHealth;
    private boolean joining;
    private boolean running;

    public EntityAttributes(LivingEntityHolder holder, List<Attribute> applicable) {
        this.holder = holder;
        int count = 0;
        for (Attribute attribute : applicable) {
            if (attribute.derived() == null) count++;
        }
        ImmutableMap.Builder<Key, AttributeInstance> mapBuilder = ImmutableMap.builderWithExpectedSize(count);
        this.instances = new AttributeInstance[count];
        this.scheduledInstances = new BitSet(count);
        int index = 0;
        int syncCount = 0;
        for (Attribute attribute : applicable) {
            if (attribute.derived() != null) continue;
            AttributeInstance instance = new AttributeInstance(attribute, holder.context, this, index);
            this.instances[index] = instance;
            mapBuilder.put(attribute.id(), instance);
            if (instance.needVanillaSync()) syncCount++;
            if (instance.nextRequiredTick() != Long.MAX_VALUE) {
                this.scheduledInstances.set(index);
            }
            index++;
        }
        this.instancesById = mapBuilder.build();
        if (syncCount == 0) {
            this.syncInstances = EMPTY_INSTANCES;
            this.dirtySyncInstances = null;
            this.maxHealth = null;
            if (!this.scheduledInstances.isEmpty()) {
                this.holder.wakeAttributes();
            }
            return;
        }
        this.syncInstances = new AttributeInstance[syncCount];
        this.dirtySyncInstances = new BitSet(syncCount);
        int syncIndex = 0;
        VanillaAttributeInstance maxHealth = null;
        for (AttributeInstance instance : this.instances) {
            if (!instance.needVanillaSync()) continue;
            if (maxHealth == null) {
                maxHealth = instance.maxHealthTarget();
            }
            instance.syncIndex(syncIndex);
            this.syncInstances[syncIndex] = instance;
            if (instance.needInitialVanillaSync()) {
                this.dirtySyncInstances.set(syncIndex);
            }
            syncIndex++;
        }
        this.maxHealth = maxHealth;
        if (!this.dirtySyncInstances.isEmpty() || nextRequiredTick() != Long.MAX_VALUE) {
            this.holder.wakeAttributes();
        }
    }

    @Nullable
    public AttributeInstance getInstance(Key attribute) {
        return this.instancesById.get(attribute);
    }

    long currentTick() {
        return this.holder.currentTick();
    }

    public void onPlayerJoin() {
        if (this.maxHealth != null) {
            this.transferHealth = null;
            this.joining = true;
            this.holder.wakeAttributes();
        }
    }

    public boolean isJoining() {
        return this.joining;
    }

    boolean isHealthRestorePending() {
        return this.joining || this.transferHealth != null;
    }

    @Nullable
    public PlayerHealthSnapshot capturePlayerHealth() {
        if (this.maxHealth == null || this.joining) {
            return null;
        }
        // 连续跨区或同步前退出时，上限可能还没恢复，沿用第一次传送前的快照。
        if (this.transferHealth != null) {
            return this.transferHealth;
        }
        return new PlayerHealthSnapshot(this.holder.entity.health(), (float) this.maxHealth.getValue());
    }

    public void onPlayerTransfer(PlayerHealthSnapshot health) {
        if (this.maxHealth != null) {
            this.transferHealth = health;
            this.holder.wakeAttributes();
        }
    }

    public void onPlayerUntrack(boolean death) {
        if (this.maxHealth == null) {
            return;
        }
        LivingEntity player = this.holder.entity;
        if (death || !player.isAlive()) {
            player.removeCustomData(PlayerHealthSnapshot.DATA_KEY);
            return;
        }
        PlayerHealthSnapshot health = this.capturePlayerHealth();
        if (health != null) {
            player.setCustomData(PlayerHealthSnapshot.DATA_KEY, health);
        }
    }

    public void clearSyncModifiers() {
        for (AttributeInstance instance : this.syncInstances) {
            instance.clearSyncModifiers();
        }
    }

    @Override
    public double getAttributeValue(Attribute attribute) {
        if (attribute.derived() != null) {
            return attribute.derive(this::getAttributeValue);
        }
        AttributeInstance instance = getInstance(attribute.id());
        return instance == null ? attribute.currentValue(this.holder.entity) : instance.getValue();
    }

    void onInstanceDirty(AttributeInstance instance) {
        int syncIndex = instance.syncIndex();
        if (syncIndex == -1 || this.dirtySyncInstances == null) {
            return;
        }
        this.dirtySyncInstances.set(syncIndex);
        if (!this.running) {
            this.holder.wakeAttributes();
        }
    }

    void onScheduleChanged(AttributeInstance instance) {
        this.scheduledInstances.set(instance.index(), instance.nextRequiredTick() != Long.MAX_VALUE);
        if (!this.running) {
            this.holder.wakeAttributes();
        }
    }

    public long runDue(long gameTick) {
        this.running = true;
        try {
            for (int index = this.scheduledInstances.nextSetBit(0); index >= 0; index = this.scheduledInstances.nextSetBit(index + 1)) {
                AttributeInstance instance = this.instances[index];
                if (instance.nextRequiredTick() <= gameTick) {
                    instance.runDue(gameTick);
                    if (instance.nextRequiredTick() == Long.MAX_VALUE) {
                        this.scheduledInstances.clear(index);
                    }
                }
            }
            this.flushDirtySyncInstances();
            if (this.joining && this.maxHealth != null) {
                this.joining = false;
                PlayerHealthSnapshot.restoreOnJoin(this.holder.entity, (float) this.maxHealth.getValue());
            } else if (this.transferHealth != null && this.maxHealth != null) {
                PlayerHealthSnapshot health = this.transferHealth;
                this.transferHealth = null;
                health.restore(this.holder.entity, (float) this.maxHealth.getValue());
            }
            return nextRequiredTick();
        } finally {
            this.running = false;
        }
    }

    public long nextRequiredTick() {
        long next = Long.MAX_VALUE;
        for (int index = this.scheduledInstances.nextSetBit(0);
             index >= 0;
             index = this.scheduledInstances.nextSetBit(index + 1)) {
            next = Math.min(next, this.instances[index].nextRequiredTick());
        }
        return next;
    }

    private void flushDirtySyncInstances() {
        if (this.dirtySyncInstances == null) {
            return;
        }
        for (int index = this.dirtySyncInstances.nextSetBit(0); index >= 0; index = this.dirtySyncInstances.nextSetBit(index + 1)) {
            AttributeInstance instance = this.syncInstances[index];
            instance.getValue();
            instance.syncToVanilla();
            this.dirtySyncInstances.clear(index);
        }
    }

    public EntityAttributesSnapshot createSnapshot() {
        CompoundTag data = new CompoundTag();
        for (AttributeInstance instance : this.instances) {
            data.putDouble(instance.attribute().snapshotKey(), instance.getValue());
        }
        return new EntityAttributesSnapshot(data);
    }
}
