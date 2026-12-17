package net.momirealms.craftengine.bukkit.plugin.agent;

import net.bytebuddy.jar.asm.*;
import net.momirealms.craftengine.core.plugin.logger.PluginLogger;
import org.jetbrains.annotations.Nullable;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;

final class BlockIdentityAgent implements ClassFileTransformer {
    private static final String OWNER = "net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase";
    private static final String INTERNAL_NAME = OWNER.replace('.', '/');
    private static final String IS_BLOCK = "(Lnet/minecraft/world/level/block/Block;)Z";
    private final Instrumentation instrumentation;
    private final PluginLogger logger;

    private BlockIdentityAgent(Instrumentation instrumentation, PluginLogger logger) {
        this.instrumentation = instrumentation;
        this.logger = logger;
    }

    static void install(Instrumentation instrumentation, PluginLogger logger) {
        BlockIdentityAgent transformer = new BlockIdentityAgent(instrumentation, logger);
        instrumentation.addTransformer(transformer);
        for (Class<?> type : instrumentation.getAllLoadedClasses()) {
            if (OWNER.equals(type.getName())) {
                if (instrumentation.removeTransformer(transformer)) {
                    logger.warn("BlockStateBase is already loaded, skipping final modifier removal from is(Block)");
                }
                return;
            }
        }
    }

    @Override
    public byte @Nullable [] transform(ClassLoader loader, String className, Class<?> classBeingRedefined, ProtectionDomain domain, byte[] bytes) {
        if (classBeingRedefined != null || !INTERNAL_NAME.equals(className)) {
            return null;
        }
        try {
            ClassReader reader = new ClassReader(bytes);
            ClassWriter writer = new ClassWriter(reader, 0);
            class IdentityVisitor extends ClassVisitor {
                private boolean changed;

                IdentityVisitor() {
                    super(Opcodes.ASM9, writer);
                }

                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                    if ("is".equals(name) && IS_BLOCK.equals(descriptor) && (access & (Opcodes.ACC_STATIC | Opcodes.ACC_FINAL)) == Opcodes.ACC_FINAL) {
                        access &= ~Opcodes.ACC_FINAL;
                        this.changed = true;
                    }
                    return super.visitMethod(access, name, descriptor, signature, exceptions);
                }
            }
            IdentityVisitor visitor = new IdentityVisitor();
            reader.accept(visitor, 0);
            return visitor.changed ? writer.toByteArray() : null;
        } catch (RuntimeException | LinkageError failure) {
            this.logger.warn("Failed to remove final from BlockStateBase#is(Block)", failure);
            return null;
        } finally {
            this.instrumentation.removeTransformer(this);
        }
    }
}
