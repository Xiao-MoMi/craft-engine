package net.momirealms.craftengine.bukkit.plugin.agent;

import net.bytebuddy.jar.asm.*;
import net.momirealms.craftengine.core.plugin.logger.PluginLogger;
import org.jetbrains.annotations.Nullable;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;

final class BlockMethodAgent implements ClassFileTransformer {
    private static final String BLOCK = "net.minecraft.world.level.block.Block";
    private static final String INTERNAL_NAME = BLOCK.replace('.', '/');
    private final Instrumentation instrumentation;
    private final PluginLogger logger;

    private BlockMethodAgent(Instrumentation instrumentation, PluginLogger logger) {
        this.instrumentation = instrumentation;
        this.logger = logger;
    }

    static void install(Instrumentation instrumentation, PluginLogger logger) {
        BlockMethodAgent transformer = new BlockMethodAgent(instrumentation, logger);
        instrumentation.addTransformer(transformer);
        for (Class<?> type : instrumentation.getAllLoadedClasses()) {
            if (BLOCK.equals(type.getName())) {
                if (instrumentation.removeTransformer(transformer)) {
                    logger.warn("Block is already loaded, skipping final modifier removal from its instance methods");
                }
                return;
            }
        }
    }

    @Override
    @Nullable
    public byte[] transform(ClassLoader loader, String className, Class<?> classBeingRedefined, ProtectionDomain domain, byte[] bytes) {
        if (classBeingRedefined != null || !INTERNAL_NAME.equals(className)) {
            return null;
        }
        try {
            ClassReader reader = new ClassReader(bytes);
            ClassWriter writer = new ClassWriter(reader, 0);
            reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                    if ((access & Opcodes.ACC_STATIC) == 0) {
                        access &= ~Opcodes.ACC_FINAL;
                    }
                    return super.visitMethod(access, name, descriptor, signature, exceptions);
                }
            }, 0);
            return writer.toByteArray();
        } catch (RuntimeException | LinkageError failure) {
            this.logger.warn("Failed to remove final from Block instance methods", failure);
            return null;
        } finally {
            this.instrumentation.removeTransformer(this);
        }
    }
}
