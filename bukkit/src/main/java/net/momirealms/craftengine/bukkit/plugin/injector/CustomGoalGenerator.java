package net.momirealms.craftengine.bukkit.plugin.injector;

import net.bytebuddy.ByteBuddy;
import net.bytebuddy.ClassFileVersion;
import net.bytebuddy.description.modifier.Visibility;
import net.bytebuddy.dynamic.DynamicType;
import net.bytebuddy.dynamic.scaffold.subclass.ConstructorStrategy;
import net.bytebuddy.implementation.FieldAccessor;
import net.bytebuddy.implementation.MethodCall;
import net.momirealms.craftengine.core.entity.goal.Goal;
import net.momirealms.craftengine.proxy.minecraft.world.entity.ai.goal.GoalProxy;
import net.momirealms.sparrow.reflection.SReflection;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.EnumSet;
import java.util.List;

import static net.bytebuddy.matcher.ElementMatchers.named;
import static net.bytebuddy.matcher.ElementMatchers.takesNoArguments;

public final class CustomGoalGenerator {
    private static final MethodHandle CONSTRUCTOR;

    static {
        try {
            DynamicType.Builder<?> builder = new ByteBuddy(ClassFileVersion.JAVA_V21)
                    .subclass(GoalProxy.CLASS, ConstructorStrategy.Default.NO_CONSTRUCTORS)
                    .name(CustomGoalGenerator.class.getPackageName() + ".CraftEngineGoal")
                    .defineField("delegate", Goal.class, Visibility.PRIVATE)
                    .defineConstructor(Visibility.PUBLIC).withParameters(Goal.class)
                    .intercept(MethodCall.invoke(GoalProxy.CLASS.getDeclaredConstructor())
                            .andThen(FieldAccessor.ofField("delegate").setsArgumentAt(0)));
            for (String name : List.of("canUse", "canContinueToUse", "start", "stop", "tick", "isInterruptible", "requiresUpdateEveryTick")) {
                Method callback = Goal.class.getMethod(name);
                String nativeName = name.equals("isInterruptible") ? "isInterruptable" : name;
                String runtimeName = SReflection.getRemapper().remapMethodName(GoalProxy.CLASS, nativeName);
                builder = builder.method(named(runtimeName).and(takesNoArguments()))
                        .intercept(MethodCall.invoke(callback).onField("delegate"));
            }
            Class<?> type = InjectorClassLoading.load(builder);
            CONSTRUCTOR = MethodHandles.lookup().findConstructor(type, MethodType.methodType(void.class, Goal.class))
                    .asType(MethodType.methodType(Object.class, Goal.class));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private CustomGoalGenerator() {
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static Object create(Goal goal) {
        Object instance;
        try {
            instance = (Object) CONSTRUCTOR.invokeExact(goal);
        } catch (Throwable t) {
            throw new IllegalStateException("Could not construct a goal", t);
        }
        GoalProxy.Flag flags = GoalProxy.Flag.INSTANCE;
        EnumSet nativeFlags = EnumSet.noneOf(((Enum) flags.move()).getDeclaringClass());
        for (Goal.Control control : goal.controls()) {
            nativeFlags.add((Enum) switch (control) {
                case MOVE -> flags.move();
                case LOOK -> flags.look();
                case JUMP -> flags.jump();
                case TARGET -> flags.target();
            });
        }
        GoalProxy.INSTANCE.setFlags(instance, nativeFlags);
        return instance;
    }
}
