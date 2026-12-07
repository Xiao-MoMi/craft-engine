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
import net.momirealms.craftengine.bukkit.entity.BukkitEntityManager;
import net.momirealms.craftengine.bukkit.entity.CustomMob;
import net.momirealms.craftengine.bukkit.entity.MobDefinitionBinding;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.minecraft.core.RegistryProxy;
import net.momirealms.craftengine.proxy.minecraft.core.registries.BuiltInRegistriesProxy;
import net.momirealms.craftengine.proxy.minecraft.nbt.CompoundTagProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityTypeProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityTypesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.MobProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.storage.ValueInputProxy;
import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.method.matcher.MethodMatcher;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

import static net.bytebuddy.matcher.ElementMatchers.*;

public final class CustomMobGenerator {
    private static final String TICK_METHOD = Objects.requireNonNull(SparrowClass.of(EntityProxy.CLASS).getDeclaredMethod(MethodMatcher.named("tick").and(MethodMatcher.takeArguments(new Class<?>[0])).and(MethodMatcher.returnType(void.class)))).getName();
    private static final Class<?> LOAD_INPUT = VersionHelper.isOrAbove1_21_6 ? ValueInputProxy.CLASS : CompoundTagProxy.CLASS;
    private static final String LOAD_METHOD = Objects.requireNonNull(SparrowClass.of(EntityProxy.CLASS).getDeclaredMethod(MethodMatcher.named("load").and(MethodMatcher.takeArguments(LOAD_INPUT)).and(MethodMatcher.returnType(void.class)))).getName();
    private static final Map<Key, CustomMobGenerator> BY_BASE = new HashMap<>();
    private static final Map<Object, CustomMobGenerator> BY_TYPE = new IdentityHashMap<>();

    static {
        try {
            // Each vanilla EntityType<T> field declares the concrete class used by its factory.
            for (Field field : EntityTypesProxy.CLASS.getFields()) {
                if (!Modifier.isStatic(field.getModifiers())
                        || field.getType() != EntityTypeProxy.CLASS
                        || !(field.getGenericType() instanceof ParameterizedType type)
                        || !(type.getActualTypeArguments()[0] instanceof Class<?> parent)
                        || !MobProxy.CLASS.isAssignableFrom(parent)) {
                    continue;
                }
                Object entityType = field.get(null);
                Key base = KeyUtils.identifierToKey(RegistryProxy.INSTANCE.getKey(BuiltInRegistriesProxy.ENTITY_TYPE, entityType));
                CustomMobGenerator generator = new CustomMobGenerator(base, parent, entityType);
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

    private CustomMobGenerator(Key base, Class<?> baseClass, Object entityType) {
        this.base = base;
        this.baseClass = baseClass;
        this.entityType = entityType;
    }

    private Object generateFactory() {
        String name = CaseFormat.LOWER_UNDERSCORE.to(CaseFormat.UPPER_CAMEL, this.base.value());
        ByteBuddy byteBuddy = new ByteBuddy(ClassFileVersion.JAVA_V21);
        DynamicType.Builder<?> builder = byteBuddy
                .subclass(this.baseClass)
                .name(CustomMobGenerator.class.getPackageName() + ".CraftEngine" + name)
                .implement(CustomMob.class)
                .defineField("ceBinding", MobDefinitionBinding.class, Visibility.PRIVATE, FieldManifestation.VOLATILE)
                .method(isDeclaredBy(CustomMob.class).and(named("binding"))).intercept(FieldAccessor.ofField("ceBinding"))
                .method(isDeclaredBy(CustomMob.class).and(named("baseType"))).intercept(FixedValue.reference(this.base))
                .method(named(LOAD_METHOD).and(takesArguments(LOAD_INPUT)).and(returns(void.class)))
                .intercept(Advice.to(LoadAdvice.class).wrap(SuperMethodCall.INSTANCE))
                .method(named(TICK_METHOD).and(takesNoArguments()).and(returns(void.class)))
                .intercept(Advice.to(TickAdvice.class).wrap(SuperMethodCall.INSTANCE));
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
            throw new IllegalStateException("Could not generate a custom mob for " + this.base, e);
        }
    }

    @Nullable
    public static CustomMobGenerator byBase(Key base) {
        return BY_BASE.get(base);
    }

    @Nullable
    public static CustomMobGenerator byType(Object type) {
        return BY_TYPE.get(type);
    }

    public Class<?> baseClass() {
        return this.baseClass;
    }

    public static final class LoadAdvice {

        @Advice.OnMethodExit
        public static void afterLoad(@Advice.This CustomMob mob) {
            if (mob.binding() == null) {
                BukkitEntityManager.instance().getDefinitionOrNull(mob);
            }
        }
    }

    public static final class TickAdvice {

        @Advice.OnMethodExit
        public static void afterTick(@Advice.This CustomMob mob) {
            BukkitEntityManager.instance().tickBehaviors(mob);
        }
    }

    public Object factory() {
        return this.factory.get();
    }

    public Object create(Object level) {
        try {
            return EntityTypeProxy.EntityFactoryProxy.INSTANCE.create(factory(), this.entityType, level);
        } catch (Throwable t) {
            throw new IllegalStateException("Could not construct a custom " + this.baseClass.getName(), t);
        }
    }
}
