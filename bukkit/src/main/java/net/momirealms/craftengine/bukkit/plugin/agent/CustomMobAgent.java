package net.momirealms.craftengine.bukkit.plugin.agent;

import net.bytebuddy.agent.builder.AgentBuilder;
import net.bytebuddy.asm.Advice;
import net.bytebuddy.asm.AsmVisitorWrapper;
import net.bytebuddy.description.method.MethodDescription;
import net.bytebuddy.dynamic.DynamicType;
import net.bytebuddy.jar.asm.ClassWriter;
import net.bytebuddy.jar.asm.Handle;
import net.bytebuddy.jar.asm.MethodVisitor;
import net.bytebuddy.jar.asm.Opcodes;
import net.bytebuddy.jar.asm.Type;
import net.bytebuddy.matcher.ElementMatcher;
import net.bytebuddy.utility.JavaModule;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.minecraft.nbt.CompoundTagProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityTypeProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.MobProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.ai.goal.GoalSelectorProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.storage.ValueInputProxy;
import net.momirealms.sparrow.reflection.SReflection;
import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import org.jetbrains.annotations.NotNull;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static net.bytebuddy.matcher.ElementMatchers.*;

public final class CustomMobAgent {

    private CustomMobAgent() {
    }

    public static void install(Instrumentation instrumentation, Class<?> factoryInterface) {
        Class<?> type = EntityTypeProxy.CLASS;
        Class<?> input = VersionHelper.isOrAbove1_21_6 ? ValueInputProxy.CLASS : CompoundTagProxy.CLASS;
        ElementMatcher.Junction<MethodDescription> load = isPublic().and(isStatic()).and(returns(Optional.class)).and(takesArgument(0, input)).and(takesArgument(1, LevelProxy.CLASS));
        ElementMatcher.Junction<MethodDescription> typedLoad = isPublic().and(isStatic()).and(returns(Optional.class)).and(takesArgument(0, type)).and(takesArgument(1, input)).and(takesArgument(2, LevelProxy.CLASS));
        ElementMatcher.Junction<MethodDescription> create = not(isStatic()).and(returns(EntityProxy.CLASS)).and(takesArgument(0, LevelProxy.CLASS));
        AtomicInteger factoryReads = new AtomicInteger();
        AtomicInteger teleportCreates = new AtomicInteger();
        MobGoalScheduling scheduling = new MobGoalScheduling();
        AsmVisitorWrapper teleportHook = teleportFactories(teleportCreates);
        AtomicReference<Throwable> error = new AtomicReference<>();
        ClassFileTransformer transformer = new AgentBuilder.Default().disableClassFormatChanges()
                .with(AgentBuilder.RedefinitionStrategy.RETRANSFORMATION)
                .with(new AgentBuilder.Listener.Adapter() {
                    @Override
                    public void onError(@NotNull String name, ClassLoader loader, JavaModule module, boolean loaded, @NotNull Throwable cause) {
                        error.set(cause);
                    }
                })
                .type(is(type))
                .transform((builder, description, loader, module, domain) -> {
                    if (description.getDeclaredMethods().filter(load).isEmpty()) {
                        throw new IllegalStateException("Missing EntityType deserialization entry point");
                    }
                    ElementMatcher.Junction<MethodDescription> withGeneration = load.and(takesArgument(2, boolean.class).or(takesArgument(3, boolean.class)));
                    DynamicType.Builder<?> patched = builder.visit(Advice.to(LoadAdvice.class).on(description.getDeclaredMethods().filter(withGeneration).isEmpty() ? load : withGeneration)).visit(Advice.to(TypedLoadAdvice.class).on(typedLoad));
                    return patched.visit(new AsmVisitorWrapper.ForDeclaredMethods().method(create,
                            (owner, method, visitor, context, pool, writerFlags, readerFlags) -> new MethodVisitor(Opcodes.ASM9, visitor) {
                                @Override
                                public void visitFieldInsn(int opcode, String fieldOwner, String fieldName, String descriptor) {
                                    super.visitFieldInsn(opcode, fieldOwner, fieldName, descriptor);
                                    if (opcode == Opcodes.GETFIELD && fieldOwner.equals(Type.getInternalName(type)) && descriptor.equals(Type.getDescriptor(factoryInterface))) {
                                        // Keep vanilla feature checks and the original factory invocation on both branches.
                                        super.visitVarInsn(Opcodes.ALOAD, 0);
                                        super.visitMethodInsn(Opcodes.INVOKESTATIC, Type.getInternalName(AgentBridge.class), "selectEntityFactory", "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", false);
                                        super.visitTypeInsn(Opcodes.CHECKCAST, Type.getInternalName(factoryInterface));
                                        factoryReads.incrementAndGet();
                                    }
                                }
                            }));
                })
                .type(is(EntityProxy.CLASS))
                .transform((builder, description, loader, module, domain) -> builder.visit(teleportHook))
                .type(is(MobProxy.CLASS))
                .transform((builder, description, loader, module, domain) -> builder.visit(scheduling.visitor()))
                .type(is(GoalSelectorProxy.CLASS))
                .transform((builder, description, loader, module, domain) -> builder.visit(scheduling.vanillaMutations()))
                .installOn(instrumentation);
        instrumentation.removeTransformer(transformer);
        if (error.get() != null || factoryReads.get() != 1) {
            throw new IllegalStateException("Could not install the entity factory hook", error.get());
        }
        if (teleportCreates.get() == 0) {
            throw new IllegalStateException("Could not locate entity construction during dimension transfer");
        }
        scheduling.verify();
    }

    private static AsmVisitorWrapper teleportFactories(AtomicInteger sites) {
        Class<?> entity = EntityProxy.CLASS;
        Class<?> type = EntityTypeProxy.CLASS;
        boolean hasReason = VersionHelper.isOrAbove1_21_2;
        Class<?>[] parameters = hasReason
                ? new Class<?>[]{LevelProxy.CLASS, SparrowClass.find("net.minecraft.world.entity.EntitySpawnReason")}
                : new Class<?>[]{LevelProxy.CLASS};
        String createName = SReflection.getRemapper().remapMethodName(type, "create", parameters);
        String createDescriptor = MethodType.methodType(entity, parameters).toMethodDescriptorString();
        String typeName = Type.getInternalName(type);
        ElementMatcher.Junction<MethodDescription> teleports = named("teleportTo").or(named("transformForAsyncTeleport"));
        for (Method method : entity.getDeclaredMethods()) {
            if (method.getReturnType() != entity && method.getReturnType() != boolean.class) {
                continue;
            }
            String vanillaName = hasReason ? "teleportCrossDimension" : (VersionHelper.isOrAbove1_21 && method.getParameterCount() == 1 ? "changeDimension" : "teleportTo");
            if (method.getName().equals(SReflection.getRemapper().remapMethodName(entity, vanillaName, method.getParameterTypes()))) {
                teleports = teleports.or(is(method));
            }
        }
        return new AsmVisitorWrapper.ForDeclaredMethods().writerFlags(ClassWriter.COMPUTE_MAXS).method(teleports,
                (owner, method, visitor, context, pool, writerFlags, readerFlags) -> new MethodVisitor(Opcodes.ASM9, visitor) {
                    @Override
                    public void visitMethodInsn(int opcode, String target, String name, String descriptor, boolean isInterface) {
                        if (opcode != Opcodes.INVOKEVIRTUAL || !target.equals(typeName) || !name.equals(createName) || !descriptor.equals(createDescriptor)) {
                            super.visitMethodInsn(opcode, target, name, descriptor, isInterface);
                            return;
                        }
                        // Scope the source to this allocation only. Teleport events and passengers can create other mobs.
                        if (!hasReason) {
                            super.visitInsn(Opcodes.ACONST_NULL);
                        }
                        super.visitVarInsn(Opcodes.ALOAD, 0);
                        super.visitLdcInsn(new Handle(Opcodes.H_INVOKEVIRTUAL, target, name, descriptor, false));
                        super.visitMethodInsn(Opcodes.INVOKESTATIC, Type.getInternalName(AgentBridge.class), "createTeleportEntity", "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/invoke/MethodHandle;)Ljava/lang/Object;", false);
                        super.visitTypeInsn(Opcodes.CHECKCAST, Type.getInternalName(entity));
                        sites.incrementAndGet();
                    }
                });
    }

    public static final class LoadAdvice {

        @Advice.OnMethodEnter
        public static Object enter(@Advice.Argument(0) Object input) {
            return AgentBridge.enterEntityCreation(input);
        }

        @Advice.OnMethodExit(onThrowable = Throwable.class)
        public static void exit(@Advice.Enter Object previous) {
            AgentBridge.exitEntityCreation(previous);
        }
    }

    public static final class TypedLoadAdvice {

        @Advice.OnMethodEnter
        public static Object enter(@Advice.Argument(1) Object input) {
            return AgentBridge.enterEntityCreation(input);
        }

        @Advice.OnMethodExit(onThrowable = Throwable.class)
        public static void exit(@Advice.Enter Object previous) {
            AgentBridge.exitEntityCreation(previous);
        }
    }
}
