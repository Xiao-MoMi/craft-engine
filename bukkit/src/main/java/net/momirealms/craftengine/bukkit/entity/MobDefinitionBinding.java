package net.momirealms.craftengine.bukkit.entity;

import net.momirealms.craftengine.core.entity.EntityDefinition;
import net.momirealms.craftengine.core.entity.behavior.EntityController;
import net.momirealms.craftengine.core.entity.behavior.EntityTicker;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.MobProxy;
import org.jetbrains.annotations.Nullable;

public final class MobDefinitionBinding {
    public final String id;
    @Nullable
    public final EntityDefinition definition;
    private boolean goalsInitialized;
    @Nullable
    private EntityController controller;
    @Nullable
    private EntityTicker ticker;

    MobDefinitionBinding(String id, @Nullable EntityDefinition definition) {
        this.id = id;
        this.definition = definition;
    }

    @Nullable
    public EntityController controller() {
        return this.controller;
    }

    boolean canTickGoals(CustomMob mob) {
        if (this.definition == null) {
            return false;
        }
        if (!this.goalsInitialized) {
            BukkitMob owner = new BukkitMob(mob);
            ConfiguredGoalSet.apply(MobProxy.INSTANCE.getGoalSelector(mob), owner, this.definition.goalSelector());
            ConfiguredGoalSet.apply(MobProxy.INSTANCE.getTargetSelector(mob), owner, this.definition.targetSelector());
            this.goalsInitialized = true;
        }
        return true;
    }

    void tickBehaviors(CustomMob mob) {
        if (this.controller == null) {
            if (this.definition == null || this.definition.behaviors().isEmpty()) {
                this.controller = EntityController.EMPTY_CONTROLLER;
                return;
            }
            this.controller = EntityController.createController(new BukkitMob(mob), this.definition.behaviors());
            this.ticker = this.controller.createTicker();
            if (EntityProxy.INSTANCE.isRemoved(mob)) {
                return;
            }
        }
        if (this.ticker != null) {
            this.ticker.tick();
        }
    }
}
