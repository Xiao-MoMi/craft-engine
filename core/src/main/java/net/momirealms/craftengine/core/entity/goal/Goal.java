package net.momirealms.craftengine.core.entity.goal;

import java.util.Set;

public interface Goal {

    enum Selector {
        GOAL, TARGET
    }

    enum Control {
        MOVE, LOOK, JUMP, TARGET
    }

    default Set<Control> controls() {
        return Set.of();
    }

    boolean canUse();

    default boolean canContinueToUse() {
        return canUse();
    }

    default void start() {
    }

    default void tick() {
    }

    default void stop() {
    }

    default boolean isInterruptible() {
        return true;
    }

    default boolean requiresUpdateEveryTick() {
        return false;
    }
}
