package net.momirealms.craftengine.bukkit.entity;

import net.momirealms.craftengine.bukkit.entity.goal.VanillaGoal;
import net.momirealms.craftengine.bukkit.plugin.injector.CustomGoalGenerator;
import net.momirealms.craftengine.core.entity.EntityDefinition;
import net.momirealms.craftengine.core.entity.goal.Goal;
import net.momirealms.craftengine.core.entity.goal.GoalSelectorConfig;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.proxy.minecraft.world.entity.MobProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.ai.goal.GoalSelectorProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.ai.goal.WrappedGoalProxy;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;

public final class MobDefinitionBinding extends EntityDefinitionBinding {
    private boolean goalsInstalled;
    private boolean targetsInstalled;
    private boolean installing;

    MobDefinitionBinding(String id, @Nullable EntityDefinition definition) {
        super(id, definition);
    }

    void initializeGoals(CustomMob mob) {
        if (super.definition == null || this.installing || (this.goalsInstalled && this.targetsInstalled)) {
            return;
        }
        this.installing = true;
        try {
            if (!this.goalsInstalled) {
                apply(mob, MobProxy.INSTANCE.getGoalSelector(mob), super.definition.goalSelector());
                this.goalsInstalled = true;
            }
            if (!this.targetsInstalled) {
                apply(mob, MobProxy.INSTANCE.getTargetSelector(mob), super.definition.targetSelector());
                this.targetsInstalled = true;
            }
        } finally {
            this.installing = false;
        }
    }

    public boolean shouldSkipWeaponGoalReassessment() {
        return this.goalsInstalled && super.definition != null && super.definition.goalSelector().mode() == GoalSelectorConfig.Mode.REPLACE;
    }

    private static void apply(CustomMob mob, Object selector, GoalSelectorConfig config) {
        boolean replacing = config.mode() == GoalSelectorConfig.Mode.REPLACE;
        if (replacing) {
            clearSelector(selector);
        }
        if (config.entries().isEmpty()) {
            return;
        }
        BukkitMob owner = new BukkitMob(mob);
        // MAX_VALUE is the selector's unclaimed-control sentinel.
        int priority = replacing ? 0 : Integer.MAX_VALUE - config.entries().size();
        for (GoalSelectorConfig.Entry entry : config.entries()) {
            try {
                Goal instance = entry.template().create(owner);
                Object goal = instance instanceof VanillaGoal nativeGoal ? nativeGoal.handle() : CustomGoalGenerator.create(instance);
                GoalSelectorProxy.INSTANCE.addGoal(selector, priority, goal);
            } catch (RuntimeException e) {
                CraftEngine.instance().logger().warn("Could not install goal " + entry.type() + " for " + owner.uuid(), e);
            }
            priority++;
        }
    }

    private static void clearSelector(Object selector) {
        Set<Object> available = GoalSelectorProxy.INSTANCE.getAvailableGoals(selector);
        Map<?, ?> locks = GoalSelectorProxy.INSTANCE.getLockedFlags(selector);
        // A removed goal can still hold flags. Snapshot both collections before stop callbacks mutate them.
        Object[] locked = locks.isEmpty() ? null : locks.values().toArray();
        if (!available.isEmpty()) {
            for (Object wrapped : available.toArray()) {
                WrappedGoalProxy.INSTANCE.stop(wrapped);
            }
        }
        if (locked != null) {
            for (Object wrapped : locked) {
                WrappedGoalProxy.INSTANCE.stop(wrapped);
            }
        }
        locks.clear();
        available.clear();
    }
}
