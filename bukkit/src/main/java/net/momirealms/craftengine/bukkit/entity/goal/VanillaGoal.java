package net.momirealms.craftengine.bukkit.entity.goal;

import net.momirealms.craftengine.core.entity.goal.Goal;
import net.momirealms.craftengine.proxy.minecraft.world.entity.ai.goal.GoalProxy;

import java.util.Set;

public record VanillaGoal(Object handle, Set<Control> controls) implements Goal {

    @Override
    public boolean canUse() {
        return GoalProxy.INSTANCE.canUse(this.handle);
    }

    @Override
    public boolean canContinueToUse() {
        return GoalProxy.INSTANCE.canContinueToUse(this.handle);
    }

    @Override
    public void start() {
        GoalProxy.INSTANCE.start(this.handle);
    }

    @Override
    public void stop() {
        GoalProxy.INSTANCE.stop(this.handle);
    }

    @Override
    public void tick() {
        GoalProxy.INSTANCE.tick(this.handle);
    }

    @Override
    public boolean isInterruptible() {
        return GoalProxy.INSTANCE.isInterruptable(this.handle);
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return GoalProxy.INSTANCE.requiresUpdateEveryTick(this.handle);
    }
}
