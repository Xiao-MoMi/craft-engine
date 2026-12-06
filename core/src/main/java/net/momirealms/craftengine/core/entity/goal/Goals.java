package net.momirealms.craftengine.core.entity.goal;

import net.momirealms.craftengine.core.registry.BuiltInRegistries;
import net.momirealms.craftengine.core.registry.Registries;
import net.momirealms.craftengine.core.registry.WritableRegistry;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.ResourceKey;

import java.util.Objects;

public abstract class Goals {

    protected Goals() {
    }

    public static GoalType register(Key id, GoalFactory factory) {
        GoalType type = new GoalType(id, Objects.requireNonNull(factory));
        ((WritableRegistry<GoalType>) BuiltInRegistries.GOAL_TYPE).register(ResourceKey.create(Registries.GOAL_TYPE.location(), id), type);
        return type;
    }
}
