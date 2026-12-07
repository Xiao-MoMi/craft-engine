package net.momirealms.craftengine.core.entity.behavior;

import net.momirealms.craftengine.core.plugin.config.ConfigSection;

@FunctionalInterface
public interface EntityBehaviorFactory {

    EntityBehaviorTemplate parse(ConfigSection entry);
}
