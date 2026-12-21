package net.momirealms.craftengine.bukkit.entity.goal;

import net.momirealms.craftengine.core.entity.goal.GoalType;
import net.momirealms.craftengine.core.entity.goal.Goals;
import net.momirealms.craftengine.core.util.Key;

public final class BukkitGoals extends Goals {
    public static final GoalType FLOAT = register(Key.ce("float"), VanillaGoals.FLOAT);
    public static final GoalType RANDOM_STROLL = register(Key.ce("random_stroll"), VanillaGoals.RANDOM_STROLL);
    public static final GoalType LOOK_AT_ENTITY = register(Key.ce("look_at_entity"), VanillaGoals.LOOK_AT_ENTITY);
    public static final GoalType AVOID_ENTITY = register(Key.ce("avoid_entity"), VanillaGoals.AVOID_ENTITY);
    public static final GoalType MELEE_ATTACK = register(Key.ce("melee_attack"), VanillaGoals.MELEE_ATTACK);
    public static final GoalType RANGED_BOW_ATTACK = register(Key.ce("ranged_bow_attack"), VanillaGoals.RANGED_BOW_ATTACK);
    public static final GoalType HURT_BY_TARGET = register(Key.ce("hurt_by_target"), VanillaGoals.HURT_BY_TARGET);
    public static final GoalType NEAREST_ATTACKABLE_TARGET = register(Key.ce("nearest_attackable_target"), VanillaGoals.NEAREST_ATTACKABLE_TARGET);

    private BukkitGoals() {
    }

    public static void init() {
    }
}
