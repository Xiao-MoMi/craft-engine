package net.momirealms.craftengine.core.entity.goal;

import net.momirealms.craftengine.core.entity.Mob;

@FunctionalInterface
public interface GoalTemplate {

    Goal create(Mob mob);
}
