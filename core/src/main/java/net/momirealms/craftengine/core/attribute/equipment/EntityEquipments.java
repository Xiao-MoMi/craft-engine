package net.momirealms.craftengine.core.attribute.equipment;

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.momirealms.craftengine.core.attribute.AttributeInstance;
import net.momirealms.craftengine.core.attribute.modifier.AttributeModifierConfig;
import net.momirealms.craftengine.core.attribute.modifier.AttributeModifierScope;
import net.momirealms.craftengine.core.entity.LivingEntityHolder;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.equipment.EquipmentSet;
import net.momirealms.craftengine.core.item.equipment.SetPotionEffect;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public final class EntityEquipments {
    private static final Map<EquipmentSetSlot, EquipmentSlotItem> EMPTY_EQUIPMENTS = Collections.emptyMap();
    private final LivingEntityHolder holder;
    private Map<EquipmentSetSlot, EquipmentSlotItem> equipments = EMPTY_EQUIPMENTS;
    private Map<Key, Integer> activeSets = Map.of();
    private boolean dirty = true;
    private volatile long setMembershipRevision;
    private long appliedSetMembershipRevision;

    public EntityEquipments(LivingEntityHolder holder) {
        this.holder = holder;
    }

    @Nullable
    public EquipmentSlotItem get(EquipmentSetSlot slot) {
        return this.equipments.get(slot);
    }

    @Nullable
    public EquipmentSlotItem add(EquipmentSetSlot slot, Item item) {
        EquipmentSlotItem newItem = EquipmentSlotItem.create(slot, item);
        if (this.equipments == EMPTY_EQUIPMENTS) {
            this.equipments = new Object2ObjectOpenHashMap<>();
        }
        EquipmentSlotItem previous = this.equipments.put(slot, newItem);
        this.holder.ifAttributesExist(attr -> {
            if (previous != null) {
                previous.removeModifiers(attr);
            }
            newItem.addOrUpdateModifiers(attr);
        });
        this.dirty = true;
        return previous;
    }

    @Nullable
    public EquipmentSlotItem remove(EquipmentSetSlot slot) {
        if (this.equipments == EMPTY_EQUIPMENTS) {
            return null;
        }
        EquipmentSlotItem removed = this.equipments.remove(slot);
        if (removed != null) {
            this.holder.ifAttributesExist(removed::removeModifiers);
            this.dirty = true;
        }
        return removed;
    }

    public void updateSets() {
        updateSets(true);
    }

    public void updateSets(boolean runTransitionActions) {
        updateSetsAndReportChange(runTransitionActions);
    }

    public boolean updateSetsAndReportChange() {
        return updateSetsAndReportChange(true);
    }

    public boolean updateSetsAndReportChange(boolean runTransitionActions) {
        long revision = this.setMembershipRevision;
        boolean refreshMemberships = revision != this.appliedSetMembershipRevision;
        if (!this.dirty && !refreshMemberships) return false;
        this.dirty = false;
        this.appliedSetMembershipRevision = revision;
        Map<Key, Integer> raw = computeRawActiveSets(refreshMemberships);
        Map<Key, Integer> previous = this.activeSets;
        if (raw.equals(previous)) {
            this.activeSets = raw;
            synchronizePotionEffects();
            return false;
        }
        this.activeSets = raw;
        Set<Key> names = new HashSet<>(previous.keySet());
        names.addAll(raw.keySet());
        for (Key name : names) {
            int oldPieces = previous.getOrDefault(name, 0);
            int newPieces = raw.getOrDefault(name, 0);
            if (oldPieces == newPieces) continue;
            CraftEngine.instance().attributeManager().equipmentSet(name)
                    .ifPresent(set -> applySetChange(set, oldPieces, newPieces, runTransitionActions));
        }
        synchronizePotionEffects();
        return true;
    }

    public int countSetPieces(Key set) {
        return this.activeSets.getOrDefault(set, 0);
    }

    private void applySetChange(EquipmentSet set, int oldPieces, int newPieces, boolean runTransitionActions) {
        int oldTier = set.effectiveTier(oldPieces);
        int newTier = set.effectiveTier(newPieces);
        if (oldTier == newTier) return;
        EquipmentSet.Entry oldEntry = set.entry(oldTier);
        if (oldEntry != null) {
            deactivateEntry(oldEntry, runTransitionActions);
        }
        EquipmentSet.Entry newEntry = set.entry(newTier);
        if (newEntry != null) {
            activateEntry(newEntry, runTransitionActions);
        }
    }

    private void activateEntry(EquipmentSet.Entry entry, boolean runTransitionActions) {
        this.holder.ifAttributesExist(attr -> {
            for (AttributeModifierConfig config : entry.modifiers()) {
                if (config.scope == AttributeModifierScope.WEAPON) continue;
                AttributeInstance instance = attr.getInstance(config.attribute);
                if (instance != null) {
                    instance.addOrUpdateModifier(config.build());
                }
            }
        });
        if (runTransitionActions) {
            entry.onActivate().run(this.holder.context);
        }
    }

    private void deactivateEntry(EquipmentSet.Entry entry, boolean runTransitionActions) {
        this.holder.ifAttributesExist(attr -> {
            for (AttributeModifierConfig config : entry.modifiers()) {
                if (config.scope == AttributeModifierScope.WEAPON) continue;
                AttributeInstance instance = attr.getInstance(config.attribute);
                if (instance != null) {
                    instance.removeModifier(config.id);
                }
            }
        });
        if (runTransitionActions) {
            entry.onDeactivate().run(this.holder.context);
        }
    }

    public void clearSetEffects() {
        this.activeSets = Map.of();
        this.dirty = false;
        this.appliedSetMembershipRevision = this.setMembershipRevision;
    }

    // Called by the serialized configuration reload; refresh on the owning entity thread.
    public void invalidateSetMemberships() {
        this.setMembershipRevision++;
    }

    private Map<Key, Integer> computeRawActiveSets(boolean refreshMemberships) {
        if (this.equipments.isEmpty()) {
            return Map.of();
        }
        if (refreshMemberships) {
            for (Map.Entry<EquipmentSetSlot, EquipmentSlotItem> entry : this.equipments.entrySet()) {
                entry.getValue().refreshMatchingSets(entry.getKey());
            }
        }
        Map<Key, Integer> setPartCount = null;
        for (EquipmentSlotItem item : this.equipments.values()) {
            List<Key> matchingSets = item.matchingSets();
            if (matchingSets.isEmpty()) {
                continue;
            }
            if (setPartCount == null) {
                setPartCount = new HashMap<>();
            }
            for (Key set : matchingSets) {
                setPartCount.merge(set, 1, Integer::sum);
            }
        }
        return setPartCount == null ? Map.of() : setPartCount;
    }

    private void synchronizePotionEffects() {
        List<SetPotionEffect> effects = null;
        for (EquipmentSlotItem item : this.equipments.values()) {
            List<SetPotionEffect> itemEffects = item.potionEffects();
            if (itemEffects.isEmpty()) {
                continue;
            }
            if (effects == null) {
                effects = new ArrayList<>();
            }
            effects.addAll(itemEffects);
        }
        for (Map.Entry<Key, Integer> activeSet : this.activeSets.entrySet()) {
            EquipmentSet set = CraftEngine.instance().attributeManager().equipmentSet(activeSet.getKey()).orElse(null);
            if (set == null) {
                continue;
            }
            EquipmentSet.Entry entry = set.entry(set.effectiveTier(activeSet.getValue()));
            List<SetPotionEffect> setEffects = entry == null ? List.of() : entry.potionEffects();
            if (setEffects.isEmpty()) {
                continue;
            }
            if (effects == null) {
                effects = new ArrayList<>();
            }
            effects.addAll(setEffects);
        }
        this.holder.potionEffects.update(effects == null ? List.of() : effects);
    }
}
