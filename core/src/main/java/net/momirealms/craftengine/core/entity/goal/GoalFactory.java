package net.momirealms.craftengine.core.entity.goal;

import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Key;

public interface GoalFactory {

    boolean supportsSelector(Goal.Selector selector);

    default boolean supportsBase(Key base) {
        return true;
    }

    GoalTemplate parse(ConfigSection entry);
}
