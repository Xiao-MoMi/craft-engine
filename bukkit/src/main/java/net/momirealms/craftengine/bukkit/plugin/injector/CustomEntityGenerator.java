package net.momirealms.craftengine.bukkit.plugin.injector;

import com.google.common.base.CaseFormat;
import com.google.common.base.Suppliers;
import net.bytebuddy.ByteBuddy;
import net.bytebuddy.ClassFileVersion;
import net.bytebuddy.asm.Advice;
import net.bytebuddy.description.modifier.FieldManifestation;
import net.bytebuddy.description.modifier.Visibility;
import net.bytebuddy.dynamic.DynamicType;
import net.bytebuddy.implementation.FieldAccessor;
import net.bytebuddy.implementation.FixedValue;
import net.bytebuddy.implementation.MethodCall;
import net.bytebuddy.implementation.SuperMethodCall;
import net.bytebuddy.implementation.bytecode.assign.Assigner;
import net.momirealms.craftengine.bukkit.entity.BukkitEntityManager;
import net.momirealms.craftengine.bukkit.entity.CustomEntity;
import net.momirealms.craftengine.bukkit.entity.CustomMob;
import net.momirealms.craftengine.bukkit.entity.EntityDefinitionBinding;
import net.momirealms.craftengine.bukkit.entity.MobDefinitionBinding;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.core.entity.EntityTypeKeys;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.minecraft.core.RegistryProxy;
import net.momirealms.craftengine.proxy.minecraft.core.registries.BuiltInRegistriesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.InteractionHandProxy;
import net.momirealms.craftengine.proxy.minecraft.world.InteractionResultProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.*;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Supplier;

import static net.bytebuddy.matcher.ElementMatchers.*;

public final class CustomEntityGenerator {
    private static final Map<Key, CustomEntityGenerator> BY_BASE = new HashMap<>();
    private static final Map<Object, CustomEntityGenerator> BY_TYPE = new IdentityHashMap<>();

    static {
        if (Config.enableCustomEntities()) {
            registerGenerators();
        }
    }

    private static void registerGenerators() {
        try {
            // Each vanilla EntityType<T> field declares the concrete class used by its factory.
            for (Field field : EntityTypesProxy.CLASS.getFields()) {
                if (!Modifier.isStatic(field.getModifiers())
                        || field.getType() != EntityTypeProxy.CLASS
                        || !(field.getGenericType() instanceof ParameterizedType type)
                        || !(type.getActualTypeArguments()[0] instanceof Class<?> parent)
                        || !EntityProxy.CLASS.isAssignableFrom(parent)) {
                    continue;
                }
                Object entityType = field.get(null);
                Key base = KeyUtils.identifierToKey(RegistryProxy.INSTANCE.getKey(BuiltInRegistriesProxy.ENTITY_TYPE, entityType));
                if (!MobProxy.CLASS.isAssignableFrom(parent) && !EntityTypeKeys.INTERACTION.equals(base) && !EntityTypeKeys.ITEM_DISPLAY.equals(base)) {
                    continue;
                }
                CustomEntityGenerator generator = new CustomEntityGenerator(base, parent, entityType);
                BY_BASE.put(base, generator);
                BY_TYPE.put(entityType, generator);
            }
        } catch (IllegalAccessException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private final Key base;
    private final Class<?> baseClass;
    private final Object entityType;
    private final Supplier<Object> factory = Suppliers.memoize(this::generateFactory);

    private CustomEntityGenerator(Key base, Class<?> baseClass, Object entityType) {
        this.base = base;
        this.baseClass = baseClass;
        this.entityType = entityType;
    }

    private Object generateFactory() {
        String name = CaseFormat.LOWER_UNDERSCORE.to(CaseFormat.UPPER_CAMEL, this.base.value());
        ByteBuddy byteBuddy = new ByteBuddy(ClassFileVersion.JAVA_V21);
        boolean mob = MobProxy.CLASS.isAssignableFrom(this.baseClass);
        DynamicType.Builder<?> builder = byteBuddy
                .subclass(this.baseClass)
                .name(CustomEntityGenerator.class.getPackageName() + ".CraftEngine" + name)
                .implement(mob ? CustomMob.class : CustomEntity.class)
                .defineField("ceBinding", EntityDefinitionBinding.class, Visibility.PRIVATE, FieldManifestation.VOLATILE)
                .method(isDeclaredBy(CustomEntity.class).and(named("binding"))).intercept(FieldAccessor.ofField("ceBinding"))
                .method(isDeclaredBy(CustomEntity.class).and(named("baseType"))).intercept(FixedValue.reference(this.base))
                .method(hasSignature(EntityReflections.LOAD))
                .intercept(Advice.to(LoadAdvice.class).wrap(SuperMethodCall.INSTANCE))
                .method(hasSignature(EntityReflections.TICK))
                .intercept(Advice.to(TickAdvice.class).wrap(SuperMethodCall.INSTANCE));
        if (mob && EntityReflections.Mob.ABSTRACT_SKELETON.isAssignableFrom(this.baseClass)) {
            builder = builder.method(hasSignature(EntityReflections.Mob.REASSESS_WEAPON_GOAL))
                    .intercept(Advice.to(WeaponGoalAdvice.class).wrap(SuperMethodCall.INSTANCE));
        }
        if (LivingEntityProxy.CLASS.isAssignableFrom(this.baseClass)) {
            builder = builder.method(hasSignature(EntityReflections.TRAVEL))
                    .intercept(Advice.to(TravelAdvice.class).wrap(SuperMethodCall.INSTANCE));
        }
        // 从 1.21.11 起 Mob.interact 可以覆写。更早版本的方法为 final，由 LegacyMobInteractListener 分发 Mob 的右键
        if (!mob || VersionHelper.isOrAbove1_21_11) {
            builder = builder
                    .method(hasSignature(EntityReflections.INTERACT))
                    .intercept(Advice.to(InteractAdvice.class).wrap(SuperMethodCall.INSTANCE));
        }
        // Paper 在给保护类插件取消攻击的机会之前，就先评估了skipAttackInteraction
        if (!VersionHelper.hasPaperPatch && !EntityTypeKeys.INTERACTION.equals(this.base)) {
            builder = builder
                    .method(hasSignature(EntityReflections.SKIP_ATTACK_INTERACTION))
                    .intercept(Advice.to(AttackAdvice.class).wrap(SuperMethodCall.INSTANCE));
        }
        try {
            Class<?> subclass = InjectorClassLoading.load(builder);
            Constructor<?> constructor = subclass.getDeclaredConstructor(EntityTypeProxy.CLASS, LevelProxy.CLASS);
            DynamicType.Builder<?> factoryBuilder = byteBuddy.subclass(Object.class)
                    .name(subclass.getName() + "$Factory")
                    .implement(EntityTypeProxy.EntityFactoryProxy.CLASS)
                    .method(isAbstract().and(isDeclaredBy(EntityTypeProxy.EntityFactoryProxy.CLASS)))
                    .intercept(MethodCall.construct(constructor).withAllArguments());
            return InjectorClassLoading.load(factoryBuilder).getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not generate a custom entity for " + this.base, e);
        }
    }

    @Nullable
    public static CustomEntityGenerator byBase(Key base) {
        return BY_BASE.get(base);
    }

    @Nullable
    public static CustomEntityGenerator byType(Object type) {
        return BY_TYPE.get(type);
    }

    public Class<?> baseClass() {
        return this.baseClass;
    }

    public static final class InteractAdvice {

        @Advice.OnMethodEnter(skipOn = Advice.OnNonDefaultValue.class)
        public static boolean enter(@Advice.This CustomEntity entity, @Advice.Argument(0) Object actor, @Advice.Argument(1) Object hand) {
            return EntityProxy.INSTANCE.getBukkitEntity(actor) instanceof Player player && BukkitEntityManager.instance().handlePlayerInteract(entity, player, hand == InteractionHandProxy.MAIN_HAND ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND);
        }

        @Advice.OnMethodExit
        public static void exit(@Advice.Enter boolean handled, @Advice.Return(readOnly = false, typing = Assigner.Typing.DYNAMIC) Object result) {
            if (handled) {
                result = InteractionResultProxy.INSTANCE.getConsume();
            }
        }
    }

    public static final class AttackAdvice {

        @Advice.OnMethodEnter(skipOn = Advice.OnNonDefaultValue.class)
        public static boolean enter(@Advice.This CustomEntity entity, @Advice.Argument(0) Object actor) {
            return EntityProxy.INSTANCE.getBukkitEntity(actor) instanceof Player player && BukkitEntityManager.instance().handlePlayerAttack(entity, player);
        }

        @Advice.OnMethodExit
        public static void exit(@Advice.Enter boolean handled, @Advice.Return(readOnly = false) boolean skip) {
            if (handled) {
                skip = true;
            }
        }
    }

    public static final class LoadAdvice {

        @Advice.OnMethodExit
        public static void afterLoad(@Advice.This CustomEntity entity) {
            BukkitEntityManager.instance().onEntityLoaded(entity);
        }
    }

    public static final class TravelAdvice {

        @Advice.OnMethodEnter(skipOn = Advice.OnNonDefaultValue.class)
        public static boolean beforeTravel(@Advice.This CustomEntity entity) {
            return BukkitEntityManager.instance().handleTravel(entity);
        }
    }

    public static final class WeaponGoalAdvice {

        @Advice.OnMethodEnter(skipOn = Advice.OnNonDefaultValue.class)
        public static boolean beforeReassessment(@Advice.This CustomMob mob) {
            return mob.binding() instanceof MobDefinitionBinding binding && binding.shouldSkipWeaponGoalReassessment();
        }
    }

    public static final class TickAdvice {

        @Advice.OnMethodExit
        public static void afterTick(@Advice.This CustomEntity entity) {
            BukkitEntityManager.instance().tickBehaviors(entity);
        }
    }

    public Object factory() {
        return this.factory.get();
    }

    public CustomEntity create(Object level) {
        try {
            return (CustomEntity) EntityTypeProxy.EntityFactoryProxy.INSTANCE.create(this.factory(), this.entityType, level);
        } catch (Throwable t) {
            throw new IllegalStateException("Could not construct a custom " + this.baseClass.getName(), t);
        }
    }
}
