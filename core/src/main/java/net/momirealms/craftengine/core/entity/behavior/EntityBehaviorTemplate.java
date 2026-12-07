package net.momirealms.craftengine.core.entity.behavior;

import net.momirealms.craftengine.core.entity.Mob;

@FunctionalInterface
public interface EntityBehaviorTemplate {

    EntityController createController(Mob mob);
}
