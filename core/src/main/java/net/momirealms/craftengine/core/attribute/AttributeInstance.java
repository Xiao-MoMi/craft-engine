package net.momirealms.craftengine.core.attribute;

import it.unimi.dsi.fastutil.objects.Object2ObjectArrayMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.momirealms.craftengine.core.attribute.base.BaseValueSource;
import net.momirealms.craftengine.core.attribute.modifier.AttributeModifier;
import net.momirealms.craftengine.core.attribute.modifier.removal.RemovalCondition;
import net.momirealms.craftengine.core.attribute.modifier.removal.RemovalContext;
import net.momirealms.craftengine.core.attribute.sync.SyncTarget;
import net.momirealms.craftengine.core.attribute.vanilla.LegacyVanillaAttributes;
import net.momirealms.craftengine.core.attribute.vanilla.VanillaAttributeInstance;
import net.momirealms.craftengine.core.attribute.vanilla.VanillaAttributes;
import net.momirealms.craftengine.core.entity.LivingEntity;
import net.momirealms.craftengine.core.entity.LivingEntityContext;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.SwapList;
import net.momirealms.craftengine.core.util.VersionHelper;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

public class AttributeInstance {
    private static final BoundSyncTarget[] EMPTY_SYNC_TARGETS = new BoundSyncTarget[0];
    private static final int REMOVAL_RETRY_TICKS = 20;

    private final Attribute attribute;
    private final EntityAttributes owner;
    private final int index;
    // Dense index in EntityAttributes.syncInstances; -1 means no supported vanilla target.
    private int syncIndex = -1;
    private final BaseValueSource baseValueSource;
    private final int baseUpdateInterval;
    private final BoundSyncTarget[] syncTargets;
    private final LivingEntityContext context;
    @Nullable
    private Map<Key, Map<Key, AttributeModifier>> byOperation;
    @Nullable
    private Map<Key, AttributeModifier> byId;
    @Nullable
    private Map<Key, TrackedModifier> trackedById;
    @Nullable
    private SwapList<TrackedModifier> trackedList;
    @Nullable
    private Map<Key, RemovalState> removalsById;
    @Nullable
    private SwapList<RemovalState> removalList;
    private long nextRemovalTick = Long.MAX_VALUE;
    private long nextTrackedTick = Long.MAX_VALUE;
    private long nextBaseTick;
    private double cachedValue;
    private boolean dirty = true;
    private double lastBase;

    public AttributeInstance(Attribute attribute, LivingEntityContext context, EntityAttributes owner, int index) {
        this.attribute = attribute;
        this.context = context;
        this.owner = owner;
        this.index = index;
        this.baseValueSource = attribute.baseValueSource().bind(context.entity);
        this.baseUpdateInterval = this.baseValueSource.updateInterval();
        this.lastBase = this.baseValueSource.resolve(context.entity);
        this.nextBaseTick = this.baseUpdateInterval > 0 ? Long.MIN_VALUE : Long.MAX_VALUE;
        this.syncTargets = bindSyncTargets(attribute.syncTargets(), context.entity);
    }

    public Attribute attribute() {
        return this.attribute;
    }

    public int index() {
        return this.index;
    }

    int syncIndex() {
        return this.syncIndex;
    }

    void syncIndex(int syncIndex) {
        this.syncIndex = syncIndex;
    }

    public double getValue() {
        if (this.dirty) {
            this.cachedValue = this.recalculate();
            this.dirty = false;
        }
        return this.cachedValue;
    }

    public boolean hasModifier(Key id) {
        return this.byId != null && this.byId.containsKey(id);
    }

    @Nullable
    public AttributeModifier getModifier(Key id) {
        return this.byId == null ? null : this.byId.get(id);
    }

    public void removeModifier(Key id) {
        boolean changed = this.removeModifierData(id);
        if (this.removalsById != null) {
            RemovalState removed = this.removalsById.remove(id);
            if (removed != null) {
                this.removalList.swapRemove(removed);
                this.refreshNextRemovalTick();
                changed = true;
            }
        }
        if (changed) {
            this.setDirty();
            this.owner.onScheduleChanged(this);
        }
    }

    private boolean removeModifierData(Key id) {
        if (this.byId == null) {
            return false;
        }
        AttributeModifier removed = this.byId.remove(id);
        boolean changed = removed != null;
        if (removed != null && this.byOperation != null) {
            Map<Key, AttributeModifier> operations = this.byOperation.get(removed.operation());
            if (operations != null) {
                operations.remove(id);
            }
        }
        if (this.trackedById != null) {
            TrackedModifier removedTracked = this.trackedById.remove(id);
            if (removedTracked != null) {
                changed = true;
                this.trackedList.swapRemove(removedTracked);
                if (this.trackedById.isEmpty()) {
                    this.nextTrackedTick = Long.MAX_VALUE;
                }
            }
        }
        return changed;
    }

    public void removeModifier(AttributeModifier modifier) {
        this.removeModifier(modifier.id());
    }

    public void addModifier(AttributeModifier modifier) {
        if (this.hasModifier(modifier.id())) {
            throw new IllegalArgumentException("Modifier is already applied on this attribute!");
        }
        this.addOrUpdateModifier(modifier);
    }

    public void addOrUpdateModifier(AttributeModifier modifier) {
        RemovalCondition removalCondition = modifier.removalCondition();
        RemovalState removalState = null;
        if (removalCondition != null) {
            long boundTick = this.owner.currentTick();
            RemovalContext removalContext = new RemovalContext(this.context, boundTick, boundTick, System.currentTimeMillis());
            if (removalCondition.test(removalContext)) {
                this.removeModifier(modifier.id());
                return;
            }
            removalState = new RemovalState(modifier.id(), removalCondition, boundTick, removalCondition.nextCheckTick(removalContext));
        }
        if (this.byId == null) {
            this.byId = new Object2ObjectArrayMap<>();
        }
        AttributeModifier oldModifier = this.byId.put(modifier.id(), modifier);
        if (modifier != oldModifier) {
            if (oldModifier != null && this.byOperation != null && !oldModifier.operation().equals(modifier.operation())) {
                Map<Key, AttributeModifier> oldOperations = this.byOperation.get(oldModifier.operation());
                if (oldOperations != null) {
                    oldOperations.remove(modifier.id());
                }
            }
            this.getModifiersByOperation(modifier.operation()).put(modifier.id(), modifier);
            this.trackIfNeeded(modifier);
            this.setDirty();
        }
        this.updateRemovalState(modifier.id(), removalState);
    }

    private void updateRemovalState(Key id, @Nullable RemovalState state) {
        if (state != null) {
            if (this.removalsById == null) {
                this.removalsById = new Object2ObjectOpenHashMap<>(6);
                this.removalList = new SwapList<>();
            }
            RemovalState previous = this.removalsById.put(id, state);
            if (previous != null) {
                this.removalList.set(previous.index(), state);
            } else {
                this.removalList.add(state);
            }
        } else {
            if (this.removalsById == null) {
                return;
            }
            RemovalState removed = this.removalsById.remove(id);
            if (removed == null) {
                return;
            }
            this.removalList.swapRemove(removed);
        }
        this.refreshNextRemovalTick();
        this.owner.onScheduleChanged(this);
    }

    private void refreshNextRemovalTick() {
        long nextTick = Long.MAX_VALUE;
        if (this.removalList != null) {
            Object[] array = this.removalList.elements();
            int size = this.removalList.size();
            for (int i = 0; i < size; i++) {
                RemovalState state = (RemovalState) array[i];
                nextTick = Math.min(nextTick, state.nextTick);
            }
        }
        this.nextRemovalTick = nextTick;
    }

    private void updateRemovalConditions(long tick) {
        if (tick < this.nextRemovalTick || this.removalList == null) {
            return;
        }
        long currentTimeMillis = System.currentTimeMillis();
        long nextTick = Long.MAX_VALUE;
        boolean changed = false;
        Object[] array = this.removalList.elements();
        int size = this.removalList.size();
        for (int i = 0; i < size;) {
            RemovalState state = (RemovalState) array[i];
            if (tick >= state.nextTick) {
                RemovalContext removalContext = new RemovalContext(this.context, state.boundTick, tick, currentTimeMillis);
                if (this.pollRemovalCondition(state, removalContext)) {
                    this.removalsById.remove(state.id);
                    this.removalList.swapRemove(state);
                    this.removeModifierData(state.id);
                    changed = true;
                    size--;
                    // 末尾条目被交换到当前位置，继续检查该位置，避免漏掉同批到期的修饰符。
                    continue;
                }
            }
            nextTick = Math.min(nextTick, state.nextTick);
            i++;
        }
        this.nextRemovalTick = nextTick;
        if (changed) {
            this.setDirty();
        }
        this.owner.onScheduleChanged(this);
    }

    private boolean pollRemovalCondition(RemovalState state, RemovalContext context) {
        try {
            if (state.condition.test(context)) {
                return true;
            }
            state.nextTick = state.condition.nextCheckTick(context);
            state.failed = false;
        } catch (RuntimeException exception) {
            state.nextTick = context.currentTick() + REMOVAL_RETRY_TICKS;
            if (!state.failed) {
                state.failed = true;
                CraftEngine.instance().logger().warn("Failed to check removal of modifier " + state.id + " for attribute " + this.attribute.id(), exception);
            }
        }
        return false;
    }

    private void trackIfNeeded(AttributeModifier modifier) {
        int interval = modifier.isDynamic() ? modifier.updateInterval() : 0;
        if (interval > 0) {
            if (this.trackedById == null) {
                this.trackedById = new Object2ObjectOpenHashMap<>(6);
                this.trackedList = new SwapList<>();
            }
            boolean condition = modifier.test(this.context);
            double amount = condition ? modifier.amount(this.context) : 0.0d;
            TrackedModifier tracked = new TrackedModifier(modifier, interval, amount, condition);
            TrackedModifier previous = this.trackedById.put(modifier.id(), tracked);
            if (previous != null) {
                // 原位替换列表中的旧快照
                this.trackedList.set(previous.index(), tracked);
            } else {
                this.trackedList.add(tracked);
            }
            // 新条目待初始化，下一 tick 强制扫描一次
            this.nextTrackedTick = Long.MIN_VALUE;
            this.owner.onScheduleChanged(this);
        } else if (this.trackedById != null) {
            TrackedModifier removed = this.trackedById.remove(modifier.id());
            if (removed != null) {
                this.trackedList.swapRemove(removed);
                // 不再有活跃的条目，无需要更新
                if (this.trackedById.isEmpty()) {
                    this.nextTrackedTick = Long.MAX_VALUE;
                }
                this.owner.onScheduleChanged(this);
            }
        }
    }

    public void updateTrackedModifiers(long tick) {
        if (tick < this.nextTrackedTick) {
            return;
        }
        SwapList<TrackedModifier> tracked = this.trackedList;
        if (tracked == null) {
            this.nextTrackedTick = Long.MAX_VALUE;
            return;
        }
        Object[] array = tracked.elements();
        int size = tracked.size();
        if (size == 0) {
            this.nextTrackedTick = Long.MAX_VALUE;
            return;
        }
        long nextDue = Long.MAX_VALUE;
        for (int i = 0; i < size; i++) {
            TrackedModifier state = (TrackedModifier) array[i];
            if (state == null || state.index() == -1) {
                continue;
            }
            if (tick >= state.nextTick) {
                this.pollModifier(state);
                state.nextTick = tick + state.interval;
            }
            nextDue = Math.min(nextDue, state.nextTick);
        }
        this.nextTrackedTick = nextDue;
    }

    private void pollModifier(TrackedModifier state) {
        AttributeModifier modifier = state.modifier;
        boolean condition;
        double amount;
        try {
            state.interval = modifier.updateInterval();
            if (state.nextTick == -1) {
                return;
            }
            condition = modifier.test(this.context);
            amount = condition ? modifier.amount(this.context) : state.amount;
        } catch (RuntimeException exception) {
            // 保留上次成功的快照，按原周期重试，避免单个修饰符中断整个实体的调度。
            if (!state.failed) {
                state.failed = true;
                CraftEngine.instance().logger().warn("Failed to update modifier " + modifier.id() + " for attribute " + this.attribute.id(), exception);
            }
            return;
        }
        state.failed = false;
        if (condition != state.condition || amount != state.amount) {
            state.amount = amount;
            state.condition = condition;
            this.setDirty();
        }
    }

    public void setDirty() {
        this.dirty = true;
        this.owner.onInstanceDirty(this);
    }

    public boolean isDirty() {
        return this.dirty;
    }

    public Map<Key, AttributeModifier> getModifiersByOperation(Key operation) {
        if (this.byOperation == null) {
            this.byOperation = new Object2ObjectArrayMap<>();
        }
        return this.byOperation.computeIfAbsent(operation, k -> new Object2ObjectOpenHashMap<>());
    }

    private void updateBaseValue() {
        double base = this.baseValueSource.resolve(this.context.entity);
        if (base != this.lastBase) {
            this.lastBase = base;
            this.setDirty();
        }
    }

    public void runDue(long tick) {
        this.updateRemovalConditions(tick);
        if (tick >= this.nextBaseTick) {
            this.updateBaseValue();
            this.nextBaseTick = tick + this.baseUpdateInterval;
        }
        this.updateTrackedModifiers(tick);
    }

    public long nextRequiredTick() {
        return Math.min(this.nextRemovalTick, Math.min(this.nextBaseTick, this.nextTrackedTick));
    }

    public double recalculate() {
        double value = this.lastBase;
        if (this.byOperation == null) {
            return this.attribute.limit(value);
        }
        Map<Key, TrackedModifier> tracked = this.trackedById;
        for (AttributeOperation operation : this.attribute.operations()) {
            Map<Key, AttributeModifier> attributeModifiers = this.byOperation.get(operation.id());
            if (attributeModifiers != null) {
                double phaseBase = value;
                for (AttributeModifier modifier : attributeModifiers.values()) {
                    // 被轮询跟踪的修饰符吃快照值——轮询点是唯一求值点，避免双重求值与异步变量的前后不一致
                    TrackedModifier snapshot = tracked == null ? null : tracked.get(modifier.id());
                    if (snapshot != null) {
                        if (snapshot.condition) {
                            value = operation.apply(phaseBase, value, snapshot.amount);
                        }
                    } else if (modifier.test(this.context)) {
                        value = operation.apply(phaseBase, value, modifier.amount(this.context));
                    }
                }
            }
        }
        return this.attribute.limit(value);
    }

    public boolean needVanillaSync() {
        return this.syncTargets.length != 0;
    }

    public boolean needInitialVanillaSync() {
        if (this.syncTargets.length == 0) return false;
        double value = getValue();
        for (BoundSyncTarget target : this.syncTargets) {
            if (target.syncTarget.evaluate(value, this.lastBase) != 0.0d) {
                return true;
            }
        }
        return false;
    }

    public void syncToVanilla() {
        if (this.syncTargets.length == 0) return;
        double value = this.cachedValue;
        double base = this.lastBase;
        for (BoundSyncTarget target : this.syncTargets) {
            double amount = target.syncTarget.evaluate(value, base);
            if (target.applied) {
                if (Double.compare(amount, target.lastAmount) == 0) continue;
            } else if (amount == 0.0d) {
                continue;
            }
            updateVanillaModifier(target, amount);
            target.lastAmount = amount;
            target.applied = amount != 0.0d;
        }
    }

    public void clearSyncModifiers() {
        for (BoundSyncTarget target : this.syncTargets) {
            if (!target.applied) continue;
            target.attribute.removeModifier(this.attribute.syncModifierId());
            target.lastAmount = 0.0d;
            target.applied = false;
        }
    }

    private void updateVanillaModifier(BoundSyncTarget target, double amount) {
        LivingEntity living = this.context.entity;
        if (target.maxHealth && !this.owner.isHealthRestorePending()) {
            double oldMaxHealth = target.attribute.getValue();
            double health = living.health();
            setVanillaModifier(target, amount);
            double newMaxHealth = target.attribute.getValue();
            if (oldMaxHealth > 0 && newMaxHealth > 0 && newMaxHealth != oldMaxHealth) {
                double newHealth = Math.min(health * newMaxHealth / oldMaxHealth, newMaxHealth);
                living.setHealth(newHealth);
            }
        } else {
            setVanillaModifier(target, amount);
        }
    }

    private void setVanillaModifier(BoundSyncTarget target, double amount) {
        if (amount == 0.0d) {
            target.attribute.removeModifier(this.attribute.syncModifierId());
        } else {
            target.attribute.addOrUpdateTransientModifier(this.attribute.syncModifierId(), target.syncTarget.operation(), amount);
        }
    }

    @Nullable
    VanillaAttributeInstance maxHealthTarget() {
        for (BoundSyncTarget target : this.syncTargets) {
            if (target.maxHealth) {
                return target.attribute;
            }
        }
        return null;
    }

    private static BoundSyncTarget[] bindSyncTargets(List<SyncTarget> targets, LivingEntity entity) {
        if (targets.isEmpty()) return EMPTY_SYNC_TARGETS;
        BoundSyncTarget[] bound = new BoundSyncTarget[targets.size()];
        int size = 0;
        for (SyncTarget target : targets) {
            VanillaAttributeInstance attribute = entity.getVanillaAttribute(target.target());
            if (attribute != null) {
                bound[size++] = new BoundSyncTarget(target, attribute);
            }
        }
        if (size == 0) return EMPTY_SYNC_TARGETS;
        return size == bound.length ? bound : Arrays.copyOf(bound, size);
    }

    private static boolean isMaxHealth(Key id) {
        if (VersionHelper.isOrAbove1_21_2) {
            return VanillaAttributes.MAX_HEALTH.equals(id);
        } else {
            return LegacyVanillaAttributes.MAX_HEALTH.equals(id);
        }
    }

    private static final class RemovalState implements SwapList.Indexed {
        private final Key id;
        private final RemovalCondition condition;
        private final long boundTick;
        private long nextTick;
        private int index = -1;
        private boolean failed;

        private RemovalState(Key id, RemovalCondition condition, long boundTick, long nextTick) {
            this.id = id;
            this.condition = condition;
            this.boundTick = boundTick;
            this.nextTick = nextTick;
        }

        @Override
        public int index() {
            return this.index;
        }

        @Override
        public void index(int index) {
            this.index = index;
        }
    }

    private static final class BoundSyncTarget {
        private final SyncTarget syncTarget;
        private final VanillaAttributeInstance attribute;
        private final boolean maxHealth;
        private double lastAmount;
        private boolean applied;

        private BoundSyncTarget(SyncTarget target, VanillaAttributeInstance attribute) {
            this.syncTarget = target;
            this.attribute = attribute;
            this.maxHealth = isMaxHealth(target.target());
        }
    }

    private static final class TrackedModifier implements SwapList.Indexed {
        private final AttributeModifier modifier;
        private long nextTick = -1;
        private int interval;
        private double amount;
        private boolean condition;
        private boolean failed;
        private int index = -1;

        private TrackedModifier(AttributeModifier modifier, int interval, double amount, boolean condition) {
            this.modifier = modifier;
            this.interval = interval;
            this.amount = amount;
            this.condition = condition;
        }

        @Override
        public int index() {
            return this.index;
        }

        @Override
        public void index(int index) {
            this.index = index;
        }
    }
}
