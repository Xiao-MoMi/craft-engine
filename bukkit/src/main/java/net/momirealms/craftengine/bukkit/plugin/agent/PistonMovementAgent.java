package net.momirealms.craftengine.bukkit.plugin.agent;

import net.bytebuddy.agent.builder.AgentBuilder;
import net.bytebuddy.asm.Advice;
import net.bytebuddy.asm.MemberSubstitution;
import net.bytebuddy.description.method.MethodDescription;
import net.bytebuddy.matcher.ElementMatcher;
import net.bytebuddy.matcher.ElementMatchers;
import net.bytebuddy.utility.JavaModule;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.core.block.DelegatingBlockState;
import net.momirealms.craftengine.core.block.setting.PushReaction;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.minecraft.core.BlockPosProxy;
import net.momirealms.craftengine.proxy.minecraft.core.DirectionProxy;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerChunkCacheProxy;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerLevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BlocksProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.piston.PistonBaseBlockProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.piston.PistonStructureResolverProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy.BlockStateBaseProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockStateProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.StateHolderProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.properties.BlockStatePropertiesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.material.PushReactionProxy;
import net.momirealms.sparrow.reflection.SReflection;
import org.jetbrains.annotations.NotNull;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

public final class PistonMovementAgent {
    private PistonMovementAgent() {
    }

    static void install(Instrumentation instrumentation, Class<?> pistonClass, Class<?> bridge) throws Exception {
        Class<?> resolver = PistonStructureResolverProxy.CLASS;
        Method resolve = resolver.getDeclaredMethod(SReflection.getRemapper().remapMethodName(resolver, "resolve"));
        Method replacement = bridge.getMethod("resolvePistonStructure", Object.class);
        bridge.getField("VANILLA_PISTON_RESOLVE").set(null, MethodHandles.publicLookup().unreflect(resolve)
                .asType(MethodType.methodType(boolean.class, Object.class)));
        ElementMatcher.Junction<MethodDescription> triggerEvent = ElementMatchers.returns(boolean.class)
                .and(ElementMatchers.takesArguments(BlockStateProxy.CLASS, LevelProxy.CLASS, BlockPosProxy.CLASS, int.class, int.class));
        ElementMatcher.Junction<MethodDescription> moveBlocks = ElementMatchers.returns(boolean.class)
                .and(ElementMatchers.takesArguments(LevelProxy.CLASS, BlockPosProxy.CLASS, DirectionProxy.CLASS, boolean.class));
        ElementMatcher.Junction<MethodDescription> isPushable = ElementMatchers.isStatic().and(ElementMatchers.returns(boolean.class))
                .and(ElementMatchers.takesArguments(BlockStateProxy.CLASS, LevelProxy.CLASS, BlockPosProxy.CLASS, DirectionProxy.CLASS, boolean.class, DirectionProxy.CLASS));
        AtomicBoolean found = new AtomicBoolean();
        AtomicReference<Throwable> error = new AtomicReference<>();
        ClassFileTransformer transformer = new AgentBuilder.Default()
                .disableClassFormatChanges()
                .with(AgentBuilder.RedefinitionStrategy.RETRANSFORMATION)
                .with(new AgentBuilder.Listener.Adapter() {
                    @Override
                    public void onError(@NotNull String name, ClassLoader loader, JavaModule module, boolean loaded, @NotNull Throwable cause) {
                        error.set(cause);
                    }
                })
                .type(ElementMatchers.is(pistonClass))
                .transform((builder, type, loader, module, domain) -> {
                    if (type.getDeclaredMethods().filter(triggerEvent).size() != 1 || type.getDeclaredMethods().filter(moveBlocks).size() != 1
                            || type.getDeclaredMethods().filter(isPushable).size() != 1) {
                        throw new IllegalStateException("Could not identify vanilla piston movement methods");
                    }
                    found.set(true);
                    return builder.visit(Advice.to(PullAdvice.class).on(triggerEvent))
                            .visit(Advice.to(MoveAdvice.class).on(moveBlocks))
                            .visit(Advice.to(PushableAdvice.class).on(isPushable))
                            .visit(MemberSubstitution.relaxed().method(ElementMatchers.is(resolve)).replaceWith(replacement).on(moveBlocks));
                })
                .installOn(instrumentation);
        instrumentation.removeTransformer(transformer);
        if (!found.get() || error.get() != null) {
            throw new IllegalStateException("Could not instrument PistonBaseBlock.triggerEvent", error.get());
        }
    }

    static MethodHandle[] createCallbacks(Instrumentation instrumentation, Class<?> bridge) throws Exception {
        bridge.getField("STICKY_PISTON").set(null, BlocksProxy.STICKY_PISTON);
        bridge.getField("CUSTOM_BLOCK_STATE").set(null, DelegatingBlockState.class);
        PistonMove.predictor = new ClientPistonStructure(instrumentation);
        MethodHandles.Lookup lookup = MethodHandles.lookup();
        MethodHandle[] callbacks = new MethodHandle[5];
        callbacks[AgentBridge.DIRECT_PULL] = lookup.findStatic(PistonMovementAgent.class, "correct", MethodType.genericMethodType(3).changeReturnType(void.class));
        callbacks[AgentBridge.BEGIN_MOVE] = lookup.findStatic(PistonMove.class, "begin", MethodType.methodType(Object.class, Object.class, Object.class, Object.class, boolean.class));
        callbacks[AgentBridge.END_MOVE] = lookup.findStatic(PistonMove.class, "finish", MethodType.methodType(void.class, Object.class, boolean.class, boolean.class));
        callbacks[AgentBridge.RESOLVE_STRUCTURE] = lookup.findStatic(PistonMove.class, "resolve", MethodType.methodType(boolean.class, Object.class));
        callbacks[AgentBridge.REJECT_ATTACHMENT] = lookup.findStatic(PistonMove.class, "rejected", MethodType.genericMethodType(5).changeReturnType(void.class));
        return callbacks;
    }

    static void correct(Object pistonState, Object level, Object pistonPos) {
        Object facing = StateHolderProxy.INSTANCE.getValue(pistonState, BlockStatePropertiesProxy.FACING);
        Object source = BlockPosProxy.INSTANCE.relative(pistonPos, facing, 2);
        Object actual = BlockGetterProxy.INSTANCE.getBlockState(level, source);
        if (!BlockStateUtils.isCustomBlock(actual)) {
            return;
        }
        // A successful pull has already vacated the source. Check what a vanilla client sees at a retained source.
        Object visual = ClientPistonStructure.visualState(actual);
        BlockStateBaseProxy states = BlockStateBaseProxy.INSTANCE;
        if (states.isAir(visual)) {
            return;
        }
        Object block = states.getBlock(visual);
        if (states.getPushReaction(visual) != PushReactionProxy.VALUES[PushReaction.PUSH_PULL.minecraftIndex(VersionHelper.isOrAbove26_3)] && block != BlocksProxy.PISTON && block != BlocksProxy.STICKY_PISTON) {
            return;
        }
        if (!PistonBaseBlockProxy.INSTANCE.isPushable(visual, level, source, DirectionProxy.INSTANCE.getOpposite(facing), false, facing)) {
            return;
        }
        // Vanilla broadcasts the block event on return, then flushes these authoritative states through chunk tracking.
        Object chunks = ServerLevelProxy.INSTANCE.getChunkSource(level);
        ServerChunkCacheProxy.INSTANCE.blockChanged(chunks, source);
        ServerChunkCacheProxy.INSTANCE.blockChanged(chunks, BlockPosProxy.INSTANCE.relative(pistonPos, facing));
    }

    public static final class PullAdvice {
        @Advice.OnMethodExit(suppress = Throwable.class)
        public static void onExit(@Advice.This Object piston,
                                  @Advice.Argument(0) Object state,
                                  @Advice.Argument(1) Object level,
                                  @Advice.Argument(2) Object pos,
                                  @Advice.Argument(3) int event,
                                  @Advice.Return boolean applied) throws Throwable {
            if (applied && event == 1 && piston == AgentBridge.STICKY_PISTON) {
                MethodHandle[] callbacks = AgentBridge.PISTON_CALLBACKS;
                if (callbacks != null) {
                    callbacks[AgentBridge.DIRECT_PULL].invokeExact(state, level, pos);
                }
            }
        }
    }

    public static final class MoveAdvice {
        @Advice.OnMethodEnter(suppress = Throwable.class)
        public static Object begin(@Advice.Argument(0) Object level,
                                   @Advice.Argument(1) Object pos,
                                   @Advice.Argument(2) Object facing,
                                   @Advice.Argument(3) boolean extending,
                                   @Advice.Local("pistonCallbacks") MethodHandle[] callbacks) throws Throwable {
            callbacks = AgentBridge.PISTON_CALLBACKS;
            if (callbacks != null) {
                return (Object) callbacks[AgentBridge.BEGIN_MOVE].invokeExact(level, pos, facing, extending);
            }
            return null;
        }

        @Advice.OnMethodExit(onThrowable = Throwable.class, suppress = Throwable.class)
        public static void end(@Advice.Enter Object scope,
                               @Advice.Local("pistonCallbacks") MethodHandle[] callbacks,
                               @Advice.Return boolean moved,
                               @Advice.Thrown Throwable error) throws Throwable {
            if (scope != null) {
                callbacks[AgentBridge.END_MOVE].invokeExact(scope, moved, error == null);
            }
        }
    }

    public static final class PushableAdvice {
        @Advice.OnMethodExit(suppress = Throwable.class)
        public static void rejected(@Advice.Argument(0) Object state,
                                    @Advice.Argument(1) Object level,
                                    @Advice.Argument(2) Object pos,
                                    @Advice.Argument(3) Object direction,
                                    @Advice.Argument(4) boolean allowDestroy,
                                    @Advice.Argument(5) Object attachment,
                                    @Advice.Return boolean pushable) throws Throwable {
            if (!pushable && !allowDestroy && direction != attachment) {
                MethodHandle[] callbacks = AgentBridge.PISTON_CALLBACKS;
                if (callbacks != null && AgentBridge.CUSTOM_BLOCK_STATE.isInstance(state)) {
                    callbacks[AgentBridge.REJECT_ATTACHMENT].invokeExact(state, level, pos, direction, attachment);
                }
            }
        }
    }
}
