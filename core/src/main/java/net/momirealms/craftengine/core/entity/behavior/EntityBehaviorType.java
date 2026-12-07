package net.momirealms.craftengine.core.entity.behavior;

import net.momirealms.craftengine.core.entity.Entity;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Key;

import java.util.Objects;

public record EntityBehaviorType<E extends Entity>(Key id, Class<E> ownerType, EntityBehaviorFactory<E> factory) {

    public ConfiguredEntityBehavior<E> parse(ConfigSection section) {
        return new ConfiguredEntityBehavior<>(this, Objects.requireNonNull(this.factory.parse(section)));
    }
}
