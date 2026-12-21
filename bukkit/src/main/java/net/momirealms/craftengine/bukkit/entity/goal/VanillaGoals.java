package net.momirealms.craftengine.bukkit.entity.goal;

import net.momirealms.craftengine.bukkit.plugin.injector.CustomEntityGenerator;
import net.momirealms.craftengine.core.entity.goal.Goal;
import net.momirealms.craftengine.core.entity.goal.GoalFactory;
import net.momirealms.craftengine.core.entity.goal.GoalTemplate;
import net.momirealms.craftengine.core.plugin.config.ConfigConstants;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.plugin.config.ConfigValue;
import net.momirealms.craftengine.core.plugin.config.KnownResourceException;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntitySelectorProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.MobProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.PathfinderMobProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.ai.goal.*;
import net.momirealms.craftengine.proxy.minecraft.world.entity.ai.goal.target.HurtByTargetGoalProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoalProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.ai.targeting.TargetingConditionsProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.monster.MonsterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.monster.RangedAttackMobProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.player.PlayerProxy;

import java.util.Set;
import java.util.function.Function;

import static net.momirealms.craftengine.core.entity.goal.Goal.Control.*;
import static net.momirealms.craftengine.core.entity.goal.Goal.Selector.GOAL;

public enum VanillaGoals implements GoalFactory {
    FLOAT(GOAL, Set.of(JUMP), entry -> FloatGoalProxy.INSTANCE::create),
    RANDOM_STROLL(GOAL, Set.of(MOVE), VanillaGoals::randomStroll),
    LOOK_AT_ENTITY(GOAL, Set.of(LOOK), VanillaGoals::lookAtEntity),
    AVOID_ENTITY(GOAL, Set.of(MOVE), VanillaGoals::avoidEntity),
    MELEE_ATTACK(GOAL, Set.of(MOVE, LOOK), VanillaGoals::meleeAttack),
    RANGED_BOW_ATTACK(GOAL, Set.of(MOVE, LOOK), VanillaGoals::rangedBowAttack),
    HURT_BY_TARGET(Goal.Selector.TARGET, Set.of(TARGET), entry -> VanillaGoals::hurtByTarget),
    NEAREST_ATTACKABLE_TARGET(Goal.Selector.TARGET, Set.of(TARGET), VanillaGoals::nearestAttackableTarget);

    private static final Class<?>[] NO_IGNORED_TYPES = new Class<?>[0];
    private final Goal.Selector selector;
    private final Set<Goal.Control> controls;
    private final Function<ConfigSection, Function<Object, Object>> parser;

    VanillaGoals(Goal.Selector selector, Set<Goal.Control> controls, Function<ConfigSection, Function<Object, Object>> parser) {
        this.selector = selector;
        this.controls = controls;
        this.parser = parser;
    }

    @Override
    public boolean supportsSelector(Goal.Selector selector) {
        return this.selector == selector;
    }

    @Override
    public boolean supportsBase(Key base) {
        CustomEntityGenerator generator = CustomEntityGenerator.byBase(base);
        if (generator == null || !MobProxy.CLASS.isAssignableFrom(generator.baseClass())) {
            return false;
        }
        Class<?> type = generator.baseClass();
        return switch (this) {
            case FLOAT, LOOK_AT_ENTITY, NEAREST_ATTACKABLE_TARGET -> true;
            case RANDOM_STROLL, AVOID_ENTITY, MELEE_ATTACK, HURT_BY_TARGET -> PathfinderMobProxy.CLASS.isAssignableFrom(type);
            case RANGED_BOW_ATTACK -> MonsterProxy.CLASS.isAssignableFrom(type) && RangedAttackMobProxy.CLASS.isAssignableFrom(type);
        };
    }

    @Override
    public GoalTemplate parse(ConfigSection entry) {
        Function<Object, Object> create = this.parser.apply(entry);
        return mob -> new VanillaGoal(create.apply(mob.minecraftEntity()), this.controls);
    }

    private static Function<Object, Object> randomStroll(ConfigSection entry) {
        double speed = positive(entry, "speed", 1.0);
        int interval = entry.getValue("interval", value -> value.getAsInt(1), 120);
        return mob -> RandomStrollGoalProxy.INSTANCE.create(mob, speed, interval);
    }

    private static Function<Object, Object> lookAtEntity(ConfigSection entry) {
        GoalEntityFilter filter = GoalEntityFilter.of(entry.getNonNullIdentifier("entity_type"));
        float range = range(entry, 8);
        float probability = entry.getValue("probability", value -> value.getAsFloat(0, 1), 0.02F);
        if (!Float.isFinite(probability)) {
            throw new KnownResourceException(ConfigConstants.PARSE_FLOAT_FAILED, entry.assemblePath("probability"), Float.toString(probability));
        }
        if (filter.searchType() == PlayerProxy.CLASS) {
            return mob -> LookAtPlayerGoalProxy.INSTANCE.create(mob, PlayerProxy.CLASS, range, probability);
        }
        Object selector = VersionHelper.isOrAbove1_21_2 ? filter.modernSelector() : null;
        return mob -> {
            Object goal = LookAtPlayerGoalProxy.INSTANCE.create(mob, filter.searchType(), range, probability);
            Object context = LookAtPlayerGoalProxy.INSTANCE.getLookAtContext(goal);
            if (VersionHelper.isOrAbove1_21_2) {
                TargetingConditionsProxy.INSTANCE.selector(context, selector);
            } else {
                TargetingConditionsProxy.INSTANCE.selectorLegacy(context, filter.matches());
            }
            return goal;
        };
    }

    private static Function<Object, Object> avoidEntity(ConfigSection entry) {
        GoalEntityFilter filter = GoalEntityFilter.of(entry.getNonNullIdentifier("entity_type"));
        float range = range(entry, 6);
        double speed = positive(entry, "speed", 1);
        double sprint = positive(entry, "sprint_speed", 1.2);
        return mob -> AvoidEntityGoalProxy.INSTANCE.create(mob, filter.searchType(), filter.matches(), range, speed, sprint, EntitySelectorProxy.INSTANCE.getNoCreativeOrSpectator());
    }

    private static Function<Object, Object> meleeAttack(ConfigSection entry) {
        double speed = positive(entry, "speed", 1);
        boolean follow = entry.getBoolean("follow_without_sight", false);
        return mob -> MeleeAttackGoalProxy.INSTANCE.create(mob, speed, follow);
    }

    private static Function<Object, Object> rangedBowAttack(ConfigSection entry) {
        double speed = positive(entry, "speed", 1);
        int interval = entry.getValue("interval", value -> value.getAsInt(1), 20);
        float range = range(entry, 15);
        return mob -> RangedBowAttackGoalProxy.INSTANCE.create(mob, speed, interval, range);
    }

    private static Object hurtByTarget(Object mob) {
        return HurtByTargetGoalProxy.INSTANCE.create(mob, NO_IGNORED_TYPES);
    }

    private static Function<Object, Object> nearestAttackableTarget(ConfigSection entry) {
        GoalEntityFilter filter = GoalEntityFilter.of(entry.getNonNullIdentifier("entity_type"));
        int interval = entry.getValue("interval", value -> value.getAsInt(0), 10);
        boolean mustSee = entry.getBoolean("must_see", true);
        boolean mustReach = entry.getBoolean("must_reach", false);
        if (VersionHelper.isOrAbove1_21_2) {
            Object selector = filter.modernSelector();
            return mob -> NearestAttackableTargetGoalProxy.INSTANCE.create(mob, filter.searchType(), interval, mustSee, mustReach, selector);
        }
        return mob -> NearestAttackableTargetGoalProxy.INSTANCE.createLegacy(mob, filter.searchType(), interval, mustSee, mustReach, filter.matches());
    }

    private static float range(ConfigSection entry, float fallback) {
        return entry.getValue("range", value -> {
            float result = (float) positive(value);
            if (!Float.isFinite(result) || result == 0) {
                throw new KnownResourceException(ConfigConstants.PARSE_FLOAT_FAILED, value.path(), Double.toString(value.getAsDouble()));
            }
            return result;
        }, fallback);
    }

    private static double positive(ConfigSection entry, String key, double fallback) {
        return entry.getValue(key, VanillaGoals::positive, fallback);
    }

    private static double positive(ConfigValue value) {
        double number = value.getAsDouble();
        if (!Double.isFinite(number)) {
            throw new KnownResourceException(ConfigConstants.PARSE_DOUBLE_FAILED, value.path(), Double.toString(number));
        }
        if (number <= 0) {
            throw new KnownResourceException("number.greater_than", value.path(), Double.toString(number), "0");
        }
        return number;
    }
}
