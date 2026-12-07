package net.momirealms.craftengine.bukkit.entity;

import net.momirealms.craftengine.core.entity.EntityDefinition;
import net.momirealms.craftengine.proxy.minecraft.world.entity.MobProxy;
import org.jetbrains.annotations.Nullable;

public final class MobDefinitionBinding extends EntityDefinitionBinding {
    private boolean goalsInitialized;

    MobDefinitionBinding(String id, @Nullable EntityDefinition definition) {
        super(id, definition);
    }

    boolean canTickGoals(CustomMob mob) {
        if (super.definition == null) {
            return false;
        }
        if (!this.goalsInitialized) {
            BukkitMob owner = new BukkitMob(mob);
            ConfiguredGoalSet.apply(MobProxy.INSTANCE.getGoalSelector(mob), owner, super.definition.goalSelector());
            ConfiguredGoalSet.apply(MobProxy.INSTANCE.getTargetSelector(mob), owner, super.definition.targetSelector());
            this.goalsInitialized = true;
        }
        return true;
    }
}
