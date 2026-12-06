package net.momirealms.craftengine.bukkit.entity;

import com.google.common.collect.Iterators;
import net.momirealms.craftengine.bukkit.entity.goal.VanillaGoal;
import net.momirealms.craftengine.bukkit.plugin.injector.CustomGoalGenerator;
import net.momirealms.craftengine.core.entity.Mob;
import net.momirealms.craftengine.core.entity.goal.Goal;
import net.momirealms.craftengine.core.entity.goal.GoalSelectorConfig;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.proxy.minecraft.world.entity.ai.goal.GoalSelectorProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.ai.goal.WrappedGoalProxy;
import org.jetbrains.annotations.NotNull;

import java.util.AbstractSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Set;

public final class ConfiguredGoalSet extends AbstractSet<Object> {
    private final Set<Object> vanilla;
    private final Set<Object> configured;
    private final boolean replace;

    private ConfiguredGoalSet(Set<Object> vanilla, Set<Object> configured, boolean replace) {
        this.vanilla = vanilla;
        this.configured = configured;
        this.replace = replace;
    }

    // Equipment changes must still update the vanilla goals while a replacement selector is active.
    public static Set<?> vanillaGoals(Set<?> goals) {
        return goals instanceof ConfiguredGoalSet managed ? managed.vanilla : goals;
    }

    public static void apply(Object selector, Mob mob, GoalSelectorConfig config) {
        Set<Object> current = GoalSelectorProxy.INSTANCE.getAvailableGoals(selector);
        Set<Object> vanilla = current;
        boolean replacing = config.mode() == GoalSelectorConfig.Mode.REPLACE;
        boolean wasReplacing = false;
        if (current instanceof ConfiguredGoalSet previous) {
            vanilla = previous.vanilla;
            wasReplacing = previous.replace;
            stop(previous.configured);
        }
        if (!replacing && config.entries().isEmpty()) {
            if (current != vanilla) {
                GoalSelectorProxy.INSTANCE.setAvailableGoals(selector, vanilla);
            }
            return;
        }
        if (replacing && !wasReplacing) {
            stop(vanilla);
        }
        Set<Object> configured = new LinkedHashSet<>();
        // MAX_VALUE is the selector's unclaimed-control sentinel. Leave all vanilla priorities ahead in append mode.
        int priority = replacing ? 0 : Integer.MAX_VALUE - config.entries().size();
        for (GoalSelectorConfig.Entry entry : config.entries()) {
            try {
                Goal instance = entry.template().create(mob);
                Object goal = instance instanceof VanillaGoal nativeGoal ? nativeGoal.handle() : CustomGoalGenerator.create(instance);
                configured.add(WrappedGoalProxy.INSTANCE.newInstance(priority, goal));
            } catch (RuntimeException e) {
                CraftEngine.instance().logger().warn("Could not create goal " + entry.type() + " for " + mob.uuid(), e);
            }
            priority++;
        }
        GoalSelectorProxy.INSTANCE.setAvailableGoals(selector, new ConfiguredGoalSet(vanilla, configured, replacing));
    }

    private static void stop(Set<Object> goals) {
        for (Object goal : goals.toArray()) {
            WrappedGoalProxy.INSTANCE.stop(goal);
        }
    }

    @NotNull
    @Override
    public Iterator<Object> iterator() {
        return this.replace ? this.configured.iterator() : Iterators.concat(this.vanilla.iterator(), this.configured.iterator());
    }

    @Override
    public int size() {
        return this.replace ? this.configured.size() : this.vanilla.size() + this.configured.size();
    }

    @Override
    public boolean add(Object goal) {
        return !this.replace && this.vanilla.add(goal);
    }
}
