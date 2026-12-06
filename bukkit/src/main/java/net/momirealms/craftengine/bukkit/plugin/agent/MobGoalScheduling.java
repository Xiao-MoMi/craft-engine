package net.momirealms.craftengine.bukkit.plugin.agent;

import net.bytebuddy.asm.AsmVisitorWrapper;
import net.bytebuddy.jar.asm.*;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.minecraft.world.entity.MobProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.ai.goal.GoalProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.ai.goal.GoalSelectorProxy;
import net.momirealms.sparrow.reflection.SReflection;

import java.util.function.Predicate;

import static net.bytebuddy.matcher.ElementMatchers.*;

final class MobGoalScheduling {
    private final String active = SReflection.getRemapper().remapMethodName(MobProxy.CLASS, "serverAiStep");
    private final String tick = SReflection.getRemapper().remapMethodName(GoalSelectorProxy.CLASS, "tick");
    private final String tickRunning = SReflection.getRemapper().remapMethodName(GoalSelectorProxy.CLASS, "tickRunningGoals", boolean.class);
    private final String selector = Type.getInternalName(GoalSelectorProxy.CLASS);
    private int activeCalls;
    private int inactiveCalls;
    private int mutationReads;

    AsmVisitorWrapper visitor() {
        return new AsmVisitorWrapper.ForDeclaredMethods().writerFlags(ClassWriter.COMPUTE_FRAMES)
                .method(namedOneOf(this.active, "inactiveTick").and(takesNoArguments()).and(returns(void.class)),
                        (owner, method, visitor, context, pool, writerFlags, readerFlags) ->
                                new SelectorCalls(visitor, method.getName().equals(this.active)));
    }

    void verify() {
        if (this.activeCalls == 0 || (VersionHelper.hasPaperPatch && this.inactiveCalls == 0)) {
            throw new IllegalStateException("Could not locate Mob's goal selector scheduling");
        }
        if (this.mutationReads < 3) {
            throw new IllegalStateException("Could not locate GoalSelector mutations");
        }
    }

    AsmVisitorWrapper vanillaMutations() {
        Class<?> type = GoalSelectorProxy.CLASS;
        Class<?> goal = GoalProxy.CLASS;
        String add = SReflection.getRemapper().remapMethodName(type, "addGoal", int.class, goal);
        String remove = SReflection.getRemapper().remapMethodName(type, "removeGoal", goal);
        String clear = SReflection.getRemapper().remapMethodName(type, "removeAllGoals", Predicate.class);
        String available = SReflection.getRemapper().remapFieldName(type, "availableGoals");
        return new AsmVisitorWrapper.ForDeclaredMethods().method(
                named(add).and(takesArguments(int.class, goal)).or(named(remove).and(takesArguments(goal)))
                        .or(named(clear).and(takesArguments(Predicate.class))),
                (owner, method, visitor, context, pool, writerFlags, readerFlags) -> new MethodVisitor(Opcodes.ASM9, visitor) {
                    @Override
                    public void visitFieldInsn(int opcode, String ownerName, String name, String descriptor) {
                        super.visitFieldInsn(opcode, ownerName, name, descriptor);
                        if (opcode == Opcodes.GETFIELD && ownerName.equals(MobGoalScheduling.this.selector) && name.equals(available)) {
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, Type.getInternalName(AgentBridge.class), "vanillaGoals", "(Ljava/util/Set;)Ljava/util/Set;", false);
                            MobGoalScheduling.this.mutationReads++;
                        }
                    }
                });
    }

    private final class SelectorCalls extends MethodVisitor {
        private final boolean activePass;

        private SelectorCalls(MethodVisitor visitor, boolean activePass) {
            super(Opcodes.ASM9, visitor);
            this.activePass = activePass;
        }

        @Override
        public void visitCode() {
            super.visitCode();
            // Both methods have only 'this' as an argument. Reserve slot 1 for the decision shared by both selectors.
            super.visitVarInsn(Opcodes.ALOAD, 0);
            super.visitMethodInsn(Opcodes.INVOKESTATIC, Type.getInternalName(AgentBridge.class), "canTickMobGoals", "(Ljava/lang/Object;)Z", false);
            super.visitVarInsn(Opcodes.ISTORE, 1);
        }

        @Override
        public void visitVarInsn(int opcode, int index) {
            super.visitVarInsn(opcode, index == 0 ? 0 : index + 1);
        }

        @Override
        public void visitIincInsn(int index, int increment) {
            super.visitIincInsn(index + 1, increment);
        }

        @Override
        public void visitLocalVariable(String name, String descriptor, String signature, Label start, Label end, int index) {
            super.visitLocalVariable(name, descriptor, signature, start, end, index == 0 ? 0 : index + 1);
        }

        @Override
        public AnnotationVisitor visitLocalVariableAnnotation(int typeRef, TypePath typePath, Label[] start, Label[] end, int[] indices, String descriptor, boolean visible) {
            int[] shifted = indices.clone();
            for (int i = 0; i < shifted.length; i++) {
                if (shifted[i] != 0) {
                    shifted[i]++;
                }
            }
            return super.visitLocalVariableAnnotation(typeRef, typePath, start, end, shifted, descriptor, visible);
        }

        @Override
        public void visitMethodInsn(int opcode, String target, String name, String descriptor, boolean isInterface) {
            boolean full = name.equals(MobGoalScheduling.this.tick) && descriptor.equals("()V");
            boolean running = name.equals(MobGoalScheduling.this.tickRunning) && descriptor.equals("(Z)V");
            if (opcode != Opcodes.INVOKEVIRTUAL || !target.equals(MobGoalScheduling.this.selector) || (!full && !running)) {
                super.visitMethodInsn(opcode, target, name, descriptor, isInterface);
                return;
            }
            // Skip just the selector invocation; the rest of Mob's AI and normal/inactive tick still run.
            Label skip = new Label();
            Label end = new Label();
            super.visitVarInsn(Opcodes.ILOAD, 1);
            super.visitJumpInsn(Opcodes.IFEQ, skip);
            super.visitMethodInsn(opcode, target, name, descriptor, isInterface);
            super.visitJumpInsn(Opcodes.GOTO, end);
            super.visitLabel(skip);
            super.visitInsn(running ? Opcodes.POP2 : Opcodes.POP);
            super.visitLabel(end);
            if (this.activePass) {
                MobGoalScheduling.this.activeCalls++;
            } else {
                MobGoalScheduling.this.inactiveCalls++;
            }
        }
    }
}
