package net.momirealms.craftengine.bukkit.plugin.injector;

import net.bytebuddy.ByteBuddy;
import net.bytebuddy.ClassFileVersion;
import net.bytebuddy.implementation.FixedValue;
import net.bytebuddy.implementation.MethodCall;
import net.bytebuddy.matcher.ElementMatchers;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.RedstoneConductor;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.constructor.SConstructor2;
import net.momirealms.sparrow.reflection.constructor.matcher.ConstructorMatcher;

import java.util.ArrayList;
import java.util.List;

public final class StatePredicateGenerator {
    private static Object alwaysTrue;
    private static Object alwaysFalse;

    private StatePredicateGenerator() {
    }

    public static void init() {
        ByteBuddy byteBuddy = new ByteBuddy(ClassFileVersion.JAVA_V21);
        String packageName = StatePredicateGenerator.class.getPackageName();
        alwaysTrue = generate(byteBuddy, packageName + ".CraftEngineAlwaysTrueStatePredicate", true);
        alwaysFalse = generate(byteBuddy, packageName + ".CraftEngineAlwaysFalseStatePredicate", false);
    }

    private static Object generate(ByteBuddy byteBuddy, String generatedClassName, boolean trueOrFalse) {
        try {
            return byteBuddy
                    .subclass(Object.class)
                    .name(generatedClassName)
                    .implement(VersionHelper.isOrAbove26_3
                            ? new Class<?>[]{BlockBehaviourProxy.StatePredicateProxy.CLASS, BlockBehaviourProxy.StateArgumentPredicateProxy.CLASS}
                            : new Class<?>[]{BlockBehaviourProxy.StatePredicateProxy.CLASS})
                    .method(ElementMatchers.named("test"))
                    .intercept(FixedValue.value(trueOrFalse))
                    .make()
                    .load(StatePredicateGenerator.class.getClassLoader())
                    .getLoaded()
                    .getDeclaredConstructor()
                    .newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Failed to generate " + generatedClassName, e);
        }
    }

    public static Object alwaysTrue() {
        return alwaysTrue;
    }

    public static Object alwaysFalse() {
        return alwaysFalse;
    }

    public static Object redstoneConductor(ImmutableBlockState state) {
        if (state.settings().isRedstoneConductor().asBoolean()) {
            return alwaysTrue;
        }
        List<RedstoneConductor> conductors = new ArrayList<>(1);
        state.behavior().let(RedstoneConductor.class, conductors::add);
        if (conductors.isEmpty()) {
            return alwaysFalse;
        }
        return ConductorPredicate.CONSTRUCTOR.newInstance(state, conductors.toArray(RedstoneConductor[]::new));
    }

    public static class ConductorPredicate {
        private static final SConstructor2 CONSTRUCTOR = generate();
        private final ImmutableBlockState state;
        private final RedstoneConductor[] conductors;

        public ConductorPredicate(ImmutableBlockState state, RedstoneConductor[] conductors) {
            this.state = state;
            this.conductors = conductors;
        }

        private static SConstructor2 generate() {
            Class<?> generated = new ByteBuddy(ClassFileVersion.JAVA_V21)
                    .subclass(ConductorPredicate.class)
                    .name(StatePredicateGenerator.class.getPackageName() + ".CraftEngineConductorPredicate")
                    .implement(BlockBehaviourProxy.StatePredicateProxy.CLASS)
                    .method(ElementMatchers.named("test"))
                    .intercept(MethodCall.invoke(ElementMatchers.named("conducts")).withArgument(1, 2))
                    .make()
                    .load(StatePredicateGenerator.class.getClassLoader())
                    .getLoaded();
            return SparrowClass.of(generated).getSparrowConstructor(ConstructorMatcher.takeArguments(ImmutableBlockState.class, RedstoneConductor[].class)).asm$2();
        }

        public final boolean conducts(Object level, Object pos) {
            for (RedstoneConductor conductor : this.conductors) {
                if (conductor.isRedstoneConductor(this.state, level, pos)) {
                    return true;
                }
            }
            return false;
        }
    }
}
