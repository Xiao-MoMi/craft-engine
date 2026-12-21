package net.momirealms.craftengine.core.entity;

import org.jetbrains.annotations.Nullable;

public interface Mob extends LivingEntity {

    boolean moveTo(double x, double y, double z, double speed);

    boolean isNavigationDone();

    void stopNavigation();

    @Nullable
    LivingEntity attackTarget();

    boolean setAttackTarget(LivingEntity target);

    boolean clearAttackTarget();
}
