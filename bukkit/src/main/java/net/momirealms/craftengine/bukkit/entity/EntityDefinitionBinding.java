package net.momirealms.craftengine.bukkit.entity;

import net.momirealms.craftengine.bukkit.util.EntityUtils;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.core.entity.EntityDefinition;
import net.momirealms.craftengine.core.entity.behavior.EntityController;
import net.momirealms.craftengine.core.entity.behavior.EntityTicker;
import net.momirealms.craftengine.core.entity.behavior.LivingEntityController;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import org.jetbrains.annotations.Nullable;

public class EntityDefinitionBinding {
    public final String id;
    @Nullable
    public final EntityDefinition definition;
    @Nullable
    private EntityController controller;
    @Nullable
    private EntityTicker ticker;

    EntityDefinitionBinding(String id, @Nullable EntityDefinition definition) {
        this.id = id;
        this.definition = definition;
    }

    @Nullable
    public EntityController controller() {
        return this.controller;
    }

    private void initializeBehaviors(CustomEntity entity) {
        if (this.controller == null) {
            if (this.definition == null || this.definition.behaviors().isEmpty()) {
                this.controller = EntityController.EMPTY_CONTROLLER;
                return;
            }
            this.controller = EntityController.createController(EntityUtils.adaptNMS(entity), this.definition.behaviors());
            this.ticker = this.controller.createTicker();
        }
    }

    EntityController controller(CustomEntity entity) {
        this.initializeBehaviors(entity);
        return this.controller;
    }

    void addedToWorld(CustomEntity entity) {
        this.controller(entity).forEach(EntityController::onAddedToWorld);
    }

    void removedFromWorld() {
        if (this.controller == null) {
            return;
        }
        this.controller.forEach(EntityController::onRemovedFromWorld);
    }

    boolean handleTravel(CustomEntity entity) {
        this.initializeBehaviors(entity);
        return EntityProxy.INSTANCE.isRemoved(entity) || LivingEntityController.dispatchTravel(this.controller);
    }

    void tickBehaviors(CustomEntity entity) {
        this.initializeBehaviors(entity);
        if (this.ticker != null && !EntityProxy.INSTANCE.isRemoved(entity)) {
            this.ticker.tick();
        }
    }
}
