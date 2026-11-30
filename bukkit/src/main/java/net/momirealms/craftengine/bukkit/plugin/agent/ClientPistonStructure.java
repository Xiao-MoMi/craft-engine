package net.momirealms.craftengine.bukkit.plugin.agent;

import net.bytebuddy.dynamic.ClassFileLocator;
import net.bytebuddy.jar.asm.ClassReader;
import net.bytebuddy.jar.asm.ClassVisitor;
import net.bytebuddy.jar.asm.ClassWriter;
import net.bytebuddy.jar.asm.MethodVisitor;
import net.bytebuddy.jar.asm.Opcodes;
import net.bytebuddy.jar.asm.Type;
import net.bytebuddy.jar.asm.commons.ClassRemapper;
import net.bytebuddy.jar.asm.commons.SimpleRemapper;
import net.momirealms.craftengine.bukkit.plugin.network.BukkitNetworkManager;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.proxy.minecraft.core.BlockPosProxy;
import net.momirealms.craftengine.proxy.minecraft.core.DirectionProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.piston.PistonStructureResolverProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockStateProxy;
import net.momirealms.sparrow.reflection.SReflection;

import java.io.IOException;
import java.lang.instrument.Instrumentation;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;

final class ClientPistonStructure {
    private final MethodHandle constructor;
    private final MethodHandle resolve;
    private final MethodHandle toPush;
    private final MethodHandle toDestroy;

    ClientPistonStructure(Instrumentation instrumentation) throws IOException, ReflectiveOperationException {
        Class<?> resolver = PistonStructureResolverProxy.CLASS;
        MethodHandles.Lookup lookup = MethodHandles.lookup();
        Class<?> projected = lookup.defineHiddenClass(projectedClass(instrumentation, resolver), false).lookupClass();
        this.constructor = lookup.findConstructor(projected, MethodType.methodType(void.class, LevelProxy.CLASS, BlockPosProxy.CLASS, DirectionProxy.CLASS, boolean.class));
        this.resolve = lookup.findVirtual(projected, SReflection.getRemapper().remapMethodName(resolver, "resolve"), MethodType.methodType(boolean.class));
        this.toPush = lookup.findVirtual(projected, SReflection.getRemapper().remapMethodName(resolver, "getToPush"), MethodType.methodType(List.class));
        this.toDestroy = lookup.findVirtual(projected, SReflection.getRemapper().remapMethodName(resolver, "getToDestroy"), MethodType.methodType(List.class));
    }

    private static byte[] projectedClass(Instrumentation instrumentation, Class<?> resolver) throws IOException {
        // Keep the running server's ordering, adhesion rules and push limit. Only block-state reads use the client mapping.
        String owner = Type.getInternalName(resolver);
        String helper = Type.getInternalName(ClientPistonStructure.class);
        String level = Type.getInternalName(LevelProxy.CLASS);
        String state = Type.getInternalName(BlockStateProxy.CLASS);
        String readState = Type.getMethodDescriptor(Type.getType(BlockStateProxy.CLASS), Type.getType(BlockPosProxy.CLASS));
        ClassWriter writer = new ClassWriter(0);
        ClassVisitor visitor = new ClassRemapper(Opcodes.ASM9, writer, new SimpleRemapper(Opcodes.ASM9, owner, helper + "$ProjectedResolver")) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                MethodVisitor method = super.visitMethod(access, name, descriptor, signature, exceptions);
                return new MethodVisitor(Opcodes.ASM9, method) {
                    @Override
                    public void visitMethodInsn(int opcode, String target, String methodName, String desc, boolean isInterface) {
                        super.visitMethodInsn(opcode, target, methodName, desc, isInterface);
                        if (opcode == Opcodes.INVOKEVIRTUAL && level.equals(target) && readState.equals(desc)) {
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, helper, "visualState", "(Ljava/lang/Object;)Ljava/lang/Object;", false);
                            super.visitTypeInsn(Opcodes.CHECKCAST, state);
                        }
                    }
                };
            }
        };
        try (ClassFileLocator locator = ClassFileLocator.ForInstrumentation.of(instrumentation, resolver)) {
            new ClassReader(locator.locate(resolver.getName()).resolve()).accept(visitor, ClassReader.SKIP_DEBUG);
        }
        return writer.toByteArray();
    }

    static Object visualState(Object raw) {
        int id = BlockStateUtils.blockStateToId(raw);
        int mapped = BukkitNetworkManager.instance().remapBlockState(id, false);
        return mapped == id ? raw : BlockStateUtils.idToBlockState(mapped);
    }

    Object predict(Object level, Object pos, Object facing, boolean extending) throws Throwable {
        Object structure = this.constructor.invoke(level, pos, facing, extending);
        if ((boolean) this.resolve.invoke(structure)) {
            return structure;
        }
        return null;
    }

    List<?> moved(Object structure) throws Throwable {
        return (List<?>) this.toPush.invoke(structure);
    }

    List<?> destroyed(Object structure) throws Throwable {
        return (List<?>) this.toDestroy.invoke(structure);
    }
}
