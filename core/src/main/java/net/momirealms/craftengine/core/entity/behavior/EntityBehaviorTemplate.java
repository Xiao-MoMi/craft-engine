package net.momirealms.craftengine.core.entity.behavior;

import net.momirealms.craftengine.core.entity.Entity;

@FunctionalInterface
public interface EntityBehaviorTemplate<E extends Entity> {

    EntityController createController(E owner);
}
