package net.momirealms.craftengine.bukkit.plugin.agent;

import net.bytebuddy.agent.builder.AgentBuilder;
import net.bytebuddy.asm.Advice;
import net.bytebuddy.asm.AsmVisitorWrapper;
import net.bytebuddy.description.method.MethodDescription;
import net.bytebuddy.jar.asm.AnnotationVisitor;
import net.bytebuddy.jar.asm.ClassWriter;
import net.bytebuddy.jar.asm.Label;
import net.bytebuddy.jar.asm.MethodVisitor;
import net.bytebuddy.jar.asm.Opcodes;
import net.bytebuddy.jar.asm.Type;
import net.bytebuddy.jar.asm.TypePath;
import net.bytebuddy.jar.asm.TypeReference;
import net.bytebuddy.utility.JavaModule;
import net.bytebuddy.utility.visitor.LocalVariableAwareMethodVisitor;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ServerboundPlayerActionPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerPlayerProxy;
import net.momirealms.craftengine.proxy.minecraft.server.network.ServerGamePacketListenerImplProxy;
import net.momirealms.craftengine.proxy.minecraft.world.InteractionHandProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.LivingEntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.item.ItemStackProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.sparrow.reflection.SReflection;
import org.jetbrains.annotations.NotNull;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static net.bytebuddy.matcher.ElementMatchers.is;

/**
 * 完成使用和主动释放时，在原版清空使用状态前标记原因。
 * LivingEntity.stopUsingItem 正常返回后派发结束回调。
 */
public final class ItemUseAgent {
    public static final int USE_START = 0;
    public static final int USE_STOP = 1;
    public static final int USE_COMPLETE = 2;
    public static final int USE_RELEASE = 3;
    public static final int USE_RELEASE_EXIT = 4;

    private static final String BRIDGE = Type.getInternalName(AgentBridge.class);
    private static final String SERVER_PLAYER = Type.getInternalName(ServerPlayerProxy.CLASS);
    private static final String ITEM_STACK = Type.getInternalName(ItemStackProxy.CLASS);

    private ItemUseAgent() {
    }

    static ClassFileTransformer install(Instrumentation instrumentation) throws NoSuchMethodException {
        Class<?> living = LivingEntityProxy.CLASS;
        Class<?> listener = ServerGamePacketListenerImplProxy.CLASS;
        Method start = resolveStartUsingItem();
        Method stop = mappedMethod(living, "stopUsingItem");
        Method complete = mappedMethod(living, "completeUsingItem");
        Method action = mappedMethod(listener, "handlePlayerAction", ServerboundPlayerActionPacketProxy.CLASS);
        Method finish = mappedMethod(ItemStackProxy.CLASS, "finishUsingItem", LevelProxy.CLASS, living);
        Method release = mappedMethod(living, "releaseUsingItem");

        AtomicBoolean finishFound = new AtomicBoolean();
        AtomicBoolean releaseFound = new AtomicBoolean();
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
                .type(is(living))
                .transform((builder, type, loader, module, domain) -> builder
                        .visit(Advice.to(StartAdvice.class).on(is(start)))
                        .visit(Advice.to(StopAdvice.class).on(is(stop)))
                        .visit(new AsmVisitorWrapper.ForDeclaredMethods().writerFlags(ClassWriter.COMPUTE_MAXS)
                                .method(is(complete), (owner, method, visitor, context, pool, writerFlags, readerFlags) ->
                                        signalAfterFinish(visitor, finish, finishFound))))
                .type(is(listener))
                .transform((builder, type, loader, module, domain) -> builder
                        .visit(new AsmVisitorWrapper.ForDeclaredMethods().writerFlags(ClassWriter.COMPUTE_FRAMES)
                                .method(is(action), (owner, method, visitor, context, pool, writerFlags, readerFlags) ->
                                        new ReleaseVisitor(visitor, method, release.getName(), releaseFound))))
                .installOn(instrumentation);

        // 外层方法匹配成功也可能缺少目标调用；此时不能向行为报告不完整的结束原因。
        if (error.get() != null || !finishFound.get() || !releaseFound.get()) {
            instrumentation.removeTransformer(transformer);
            throw new IllegalStateException("Could not install item use hooks: finishUsingItem=" + finishFound.get() + ", releaseUsingItem=" + releaseFound.get(), error.get());
        }
        return transformer;
    }

    private static Method mappedMethod(Class<?> owner, String name, Class<?>... parameters) throws NoSuchMethodException {
        String mapped = SReflection.getRemapper().remapMethodName(owner, name, parameters);
        return owner.getDeclaredMethod(mapped, parameters);
    }

    private static Method resolveStartUsingItem() throws NoSuchMethodException {
        // Paper 的单参数入口会转调 forceUpdate 重载。挂在实际实现上可以覆盖两个入口并避免重复通知。
        try {
            return LivingEntityProxy.CLASS.getDeclaredMethod("startUsingItem", InteractionHandProxy.CLASS, boolean.class);
        } catch (NoSuchMethodException ignored) {
            return mappedMethod(LivingEntityProxy.CLASS, "startUsingItem", InteractionHandProxy.CLASS);
        }
    }

    public static final class StartAdvice {
        @Advice.OnMethodExit
        public static void onExit(@Advice.This Object entity) {
            // 等原版写入使用中的物品和手，再由 tracker 过滤空栈和重复开始。
            AgentBridge.itemUse(entity, USE_START);
        }
    }

    public static final class StopAdvice {
        @Advice.OnMethodExit
        public static void onExit(@Advice.This Object entity) {
            // 原版已清空使用状态，onUseEnd 可以立即开始下一次使用。
            AgentBridge.itemUse(entity, USE_STOP);
        }
    }

    private static MethodVisitor signalAfterFinish(MethodVisitor visitor, Method finish, AtomicBoolean found) {
        String finishDescriptor = Type.getMethodDescriptor(finish);
        return new MethodVisitor(Opcodes.ASM9, visitor) {
            @Override
            public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean isInterface) {
                super.visitMethodInsn(opcode, owner, name, descriptor, isInterface);
                // 取消消费也会进入 completeUsingItem。只有 finishUsingItem 正常返回才算完成。
                // 回调只消耗自己压入的两个参数，栈上的返回物品仍交给原版处理。
                if (opcode == Opcodes.INVOKEVIRTUAL && ITEM_STACK.equals(owner) && finish.getName().equals(name) && finishDescriptor.equals(descriptor)) {
                    emitSignal(visitor, 0, USE_COMPLETE);
                    found.set(true);
                }
            }
        };
    }

    private static final class ReleaseVisitor extends LocalVariableAwareMethodVisitor {
        private final String releaseName;
        private final AtomicBoolean found;
        private final Label start = new Label();
        private final Label end = new Label();
        private final Label onThrow = new Label();
        private boolean matched;

        private ReleaseVisitor(MethodVisitor visitor, MethodDescription method, String releaseName, AtomicBoolean found) {
            super(visitor, method);
            this.releaseName = releaseName;
            this.found = found;
        }

        @Override
        public void visitCode() {
            super.visitCode();
            // 异常表按顺序匹配。先登记清理分支，原版的 catch 才会在标记清理后收到重抛的异常。
            super.visitTryCatchBlock(this.start, this.end, this.onThrow, null);
        }

        @Override
        public AnnotationVisitor visitTryCatchAnnotation(int typeRef, TypePath path, String descriptor, boolean visible) {
            int index = new TypeReference(typeRef).getTryCatchBlockIndex();
            return super.visitTryCatchAnnotation(TypeReference.newTryCatchReference(index + 1).getValue(), path, descriptor, visible);
        }

        @Override
        public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean isInterface) {
            if (opcode != Opcodes.INVOKEVIRTUAL || !SERVER_PLAYER.equals(owner) || !this.releaseName.equals(name) || !"()V".equals(descriptor)) {
                super.visitMethodInsn(opcode, owner, name, descriptor, isInterface);
                return;
            }
            if (this.matched) {
                throw new IllegalStateException("Ambiguous releaseUsingItem calls in handlePlayerAction");
            }
            this.matched = true;
            // 只标记松键包中的这次虚调用。保存接收者，异常退出时操作数栈上只剩抛出的异常。
            int playerSlot = this.getFreeOffset();
            super.visitInsn(Opcodes.DUP);
            super.visitVarInsn(Opcodes.ASTORE, playerSlot);
            emitSignal(this.mv, playerSlot, USE_RELEASE);
            super.visitLabel(this.start);
            super.visitMethodInsn(opcode, owner, name, descriptor, isInterface);
            super.visitLabel(this.end);

            Label onReturn = new Label();
            super.visitJumpInsn(Opcodes.GOTO, onReturn);
            super.visitLabel(this.onThrow);
            emitSignal(this.mv, playerSlot, USE_RELEASE_EXIT);
            super.visitInsn(Opcodes.ATHROW);
            super.visitLabel(onReturn);
            emitSignal(this.mv, playerSlot, USE_RELEASE_EXIT);
        }

        @Override
        public void visitMaxs(int maxStack, int maxLocals) {
            if (!this.matched) {
                throw new IllegalStateException("Missing releaseUsingItem call in handlePlayerAction");
            }
            super.visitMaxs(maxStack, maxLocals);
            this.found.set(true);
        }
    }

    private static void emitSignal(MethodVisitor visitor, int playerSlot, int action) {
        visitor.visitVarInsn(Opcodes.ALOAD, playerSlot);
        visitor.visitLdcInsn(action);
        visitor.visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE, "itemUse", "(Ljava/lang/Object;I)V", false);
    }
}
