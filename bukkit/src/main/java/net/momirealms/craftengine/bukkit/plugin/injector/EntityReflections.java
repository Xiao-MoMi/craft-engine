package net.momirealms.craftengine.bukkit.plugin.injector;

import net.bytebuddy.description.method.MethodDescription;
import net.bytebuddy.description.method.MethodDescription.SignatureToken;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.minecraft.nbt.CompoundTagProxy;
import net.momirealms.craftengine.proxy.minecraft.world.InteractionHandProxy;
import net.momirealms.craftengine.proxy.minecraft.world.InteractionResultProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.LivingEntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.monster.skeleton.AbstractSkeletonProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.player.PlayerProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.storage.ValueInputProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.Vec3Proxy;
import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.method.matcher.MethodMatcher;

import java.lang.reflect.Method;

import static net.momirealms.sparrow.reflection.method.matcher.MethodMatcher.takeArguments;

final class EntityReflections {
    static final SignatureToken LOAD = signature(EntityProxy.CLASS, "load", void.class,
            takeArguments(VersionHelper.isOrAbove1_21_6 ? ValueInputProxy.CLASS : CompoundTagProxy.CLASS));
    static final SignatureToken TICK = signature(EntityProxy.CLASS, "tick", void.class, takeArguments(new Class<?>[0]));
    static final SignatureToken TRAVEL = signature(LivingEntityProxy.CLASS, "travel", void.class, takeArguments(Vec3Proxy.CLASS));
    static final SignatureToken INTERACT = signature(EntityProxy.CLASS, "interact", InteractionResultProxy.CLASS,
            VersionHelper.isOrAbove26_1
                    ? takeArguments(PlayerProxy.CLASS, InteractionHandProxy.CLASS, Vec3Proxy.CLASS)
                    : takeArguments(PlayerProxy.CLASS, InteractionHandProxy.CLASS));
    static final SignatureToken SKIP_ATTACK_INTERACTION = signature(EntityProxy.CLASS, "skipAttackInteraction", boolean.class,
            takeArguments(EntityProxy.CLASS));

    static final class Mob {
        static final Class<?> ABSTRACT_SKELETON = VersionHelper.isOrAbove1_21_11
                ? AbstractSkeletonProxy.CLASS
                : net.momirealms.craftengine.proxy.minecraft.world.entity.monster.AbstractSkeletonProxy.CLASS;
        static final SignatureToken REASSESS_WEAPON_GOAL = signature(ABSTRACT_SKELETON, "reassessWeaponGoal", void.class, takeArguments(new Class<?>[0]));
    }

    private EntityReflections() {
    }

    private static SignatureToken signature(Class<?> owner, String name, Class<?> returnType, MethodMatcher parameters) {
        Method method = SparrowClass.of(owner).getDeclaredMethod(MethodMatcher.returnType(returnType)
                .and(MethodMatcher.named(name)).and(parameters));
        if (method == null) {
            throw new IllegalStateException("Missing method " + owner.getName() + "." + name + " returning " + returnType.getTypeName());
        }
        // Concrete entity bases can override these methods. Match the JVM signature regardless of the declaring class.
        return new MethodDescription.ForLoadedMethod(method).asSignatureToken();
    }
}
