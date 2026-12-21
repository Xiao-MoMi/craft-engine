package net.momirealms.craftengine.core.entity.behavior;

import net.momirealms.craftengine.core.entity.Entity;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;

@FunctionalInterface
public interface EntityBehaviorFactory<E extends Entity> {

    EntityBehaviorTemplate<E> parse(ConfigSection entry);
}
