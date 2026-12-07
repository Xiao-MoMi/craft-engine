package net.momirealms.craftengine.core.entity.behavior;

import net.momirealms.craftengine.core.entity.Entity;

public record ConfiguredEntityBehavior<E extends Entity>(EntityBehaviorType<E> type, EntityBehaviorTemplate<E> template) {

    public EntityController createController(Entity owner) {
        return this.template.createController(this.type.ownerType().cast(owner));
    }
}
