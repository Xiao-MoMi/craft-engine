package net.momirealms.craftengine.bukkit.plugin.injector;

import net.momirealms.craftengine.bukkit.block.entity.renderer.display.BukkitDestroyStageDisplayRecorder;
import net.momirealms.craftengine.bukkit.util.LightUtils;
import net.momirealms.craftengine.core.block.BlockStateWrapper;
import net.momirealms.craftengine.core.block.DelegatingBlockState;
import net.momirealms.craftengine.core.block.EmptyBlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.InactiveBlockDefinition;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.render.ConstantBlockEntityRenderer;
import net.momirealms.craftengine.core.block.entity.render.display.DestroyStageDisplayEntitySetting;
import net.momirealms.craftengine.core.block.entity.render.display.DestroyStageDisplayRecorder;
import net.momirealms.craftengine.core.block.setting.BlockSettings;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.util.SectionPosUtils;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.SectionPos;
import net.momirealms.craftengine.core.world.chunk.CEChunk;
import net.momirealms.craftengine.core.world.chunk.CESection;
import net.momirealms.craftengine.core.world.chunk.InjectedStorage;
import net.momirealms.craftengine.proxy.minecraft.world.level.chunk.LevelChunkSectionProxy;
import org.jetbrains.annotations.Nullable;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

public final class WorldStorageInjector {
    private static final ThreadLocal<BlockEntity> EDITED_ENTITY = new ThreadLocal<>();

    private WorldStorageInjector() {
    }

    // 注入某个section，根据配置文件里的注册目标对象而定
    // callback负责是否需要将注入对象设置回去
    public static void inject(Object nmsSection,
                              CESection ceSection,
                              CEChunk ceChunk,
                              SectionPos pos,
                              Consumer<Object> callback) {
        InjectedStorage storage;
        if (Config.injectPaletteOrSection()) {
            Object container = LevelChunkSectionProxy.INSTANCE.getStates(nmsSection);
            if (container instanceof InjectedStorage.Palette holder) {
                storage = holder;
            } else {
                storage = ChunkStorageAdapters.createPalette(container);
                LevelChunkSectionProxy.INSTANCE.setStates(nmsSection, storage);
            }
        } else if (nmsSection instanceof InjectedStorage.Section holder) {
            storage = holder;
        } else {
            storage = ChunkStorageAdapters.createSection(nmsSection);
            callback.accept(storage);
        }
        storage.setChunk(ceChunk);
        storage.setSection(ceSection);
        storage.setPos(pos);
        storage.setActive(true);
    }

    public static boolean isSectionInjected(Object section) {
        return getInjectedStorage(section) != null;
    }

    @Nullable
    public static InjectedStorage getInjectedStorage(Object section) {
        if (Config.injectPaletteOrSection()) {
            Object container = LevelChunkSectionProxy.INSTANCE.getStates(section);
            return container instanceof InjectedStorage.Palette holder ? holder : null;
        }
        return section instanceof InjectedStorage.Section holder ? holder : null;
    }

    public static void uninject(Object section) {
        InjectedStorage holder = getInjectedStorage(section);
        if (holder != null) {
            holder.setActive(false);
        }
    }

    public static void compareAndUpdateBlockState(int x, int y, int z, Object newState, Object previousState, InjectedStorage holder) {
        updateBlockState(x, y, z, newState, previousState, holder, true, null);
    }

    public static boolean replaceEditedEntity(BlockEntity entity, BooleanSupplier write) {
        BlockEntity previous = EDITED_ENTITY.get();
        EDITED_ENTITY.set(entity);
        try {
            return write.getAsBoolean();
        } finally {
            if (previous == null) {
                EDITED_ENTITY.remove();
            } else {
                EDITED_ENTITY.set(previous);
            }
        }
    }

    public static void updateEditedBlockState(int x, int y, int z, Object newState, ImmutableBlockState previous, InjectedStorage holder, @Nullable BlockEntity replacement) {
        BlockStateWrapper previousBlock = previous.customBlockState();
        Object previousState = previousBlock == null ? newState : previousBlock.minecraftState();
        updateBlockState(x, y, z, newState, previousState, holder, false, replacement);
    }

    private static void updateBlockState(int x, int y, int z, Object newState, Object previousState, InjectedStorage holder, boolean runPreRemove, @Nullable BlockEntity replacement) {
        CESection section = holder.section();
        if (newState instanceof DelegatingBlockState custom) {
            ImmutableBlockState next = custom.blockState();
            if (next == null) {
                return;
            }
            ImmutableBlockState previous = section.setBlockState(x, y, z, next);
            if (previous != next || replacement != null) {
                updateCustomBlock(holder, section, x, y, z, previous, next, previousState, newState, runPreRemove, replacement);
            }
        } else {
            ImmutableBlockState previous = section.setBlockState(x, y, z, EmptyBlockDefinition.STATE);
            if (previous != null && !previous.isEmpty()) {
                removeCustomBlock(holder, section, x, y, z, previous, previousState, runPreRemove);
            }
        }
    }

    private static void updateCustomBlock(InjectedStorage holder,
                                          CESection section,
                                          int x, int y, int z,
                                          ImmutableBlockState previous,
                                          ImmutableBlockState next,
                                          Object previousState,
                                          Object newState,
                                          boolean runPreRemove,
                                          @Nullable BlockEntity replacement) {
        CEChunk chunk = holder.chunk();
        chunk.setUnsaved(true);
        int blockX = chunk.chunkPos.x * 16 + x;
        int blockY = section.sectionY * 16 + y;
        int blockZ = chunk.chunkPos.z * 16 + z;
        BlockSettings settings = previous.settings();
        if (settings != null && settings.destroyStageDisplay() != null) {
            DestroyStageDisplayRecorder.PosKey key = new DestroyStageDisplayRecorder.PosKey(chunk.world.uuid(), BlockPos.asLong(blockX, blockY, blockZ));
            DestroyStageDisplayEntitySetting stages = next.settings().destroyStageDisplay();
            if (stages == null) {
                BukkitDestroyStageDisplayRecorder.INSTANCE.remove(key);
            } else {
                BukkitDestroyStageDisplayRecorder.INSTANCE.swap(key, stages);
            }
        }

        boolean removeEntity = (previous.owner() != next.owner() || replacement != null) && mayHaveBlockEntity(previous);
        boolean removeRenderer = !previous.isEmpty() && previous.hasConstantBlockEntityRenderer();
        if (removeEntity || removeRenderer || next.hasBlockEntity() || next.hasConstantBlockEntityRenderer()) {
            BlockPos pos = replacement == null ? new BlockPos(blockX, blockY, blockZ) : replacement.pos;
            if (removeEntity) {
                removeBlockEntity(chunk, pos, runPreRemove && chunk.isLoaded());
            }
            // Keep the old renderer available when the replacement also has one.
            ConstantBlockEntityRenderer renderer = removeRenderer
                    ? chunk.removeConstantBlockEntityRenderer(pos, !next.hasConstantBlockEntityRenderer())
                    : null;
            if (replacement != null) {
                chunk.addBlockEntity(replacement);
            } else if (next.hasBlockEntity()) {
                updateBlockEntity(chunk, pos, next);
            }
            if (next.hasConstantBlockEntityRenderer()) {
                chunk.addConstantBlockEntityRenderer(pos, next, renderer);
            }
        }

        if (Config.enableBlockLightSystem() && chunk.isLoaded()) {
            Object visual = next.visualBlockState().minecraftState();
            boolean update = previous.isEmpty()
                    ? LightUtils.hasDifferentLightProperties(newState, visual)
                    : (LightUtils.hasDifferentLightProperties(visual, newState) || LightUtils.hasDifferentLightProperties(newState, previousState));
            if (update) {
                notifyLightChanged(chunk, holder.pos(), x, y, z);
            }
        }
    }

    private static void removeCustomBlock(InjectedStorage holder, CESection section, int x, int y, int z, ImmutableBlockState previous, Object previousState, boolean runPreRemove) {
        CEChunk chunk = holder.chunk();
        chunk.setUnsaved(true);
        int blockX = chunk.chunkPos.x * 16 + x;
        int blockY = section.sectionY * 16 + y;
        int blockZ = chunk.chunkPos.z * 16 + z;
        boolean removeEntity = mayHaveBlockEntity(previous);
        if (removeEntity || previous.hasConstantBlockEntityRenderer()) {
            BlockPos pos = new BlockPos(blockX, blockY, blockZ);
            if (removeEntity) {
                removeBlockEntity(chunk, pos, runPreRemove);
            }
            if (previous.hasConstantBlockEntityRenderer()) {
                chunk.removeConstantBlockEntityRenderer(pos);
            }
        }
        BlockSettings settings = previous.settings();
        if (settings != null && settings.destroyStageDisplay() != null) {
            BukkitDestroyStageDisplayRecorder.INSTANCE.remove(new DestroyStageDisplayRecorder.PosKey(chunk.world.uuid(), BlockPos.asLong(blockX, blockY, blockZ)));
        }
        if (Config.enableBlockLightSystem() && chunk.isLoaded()) {
            BlockStateWrapper visual = previous.visualBlockState();
            if (visual != null && LightUtils.hasDifferentLightProperties(previousState, visual.minecraftState())) {
                notifyLightChanged(chunk, holder.pos(), x, y, z);
            }
        }
    }

    private static boolean mayHaveBlockEntity(ImmutableBlockState state) {
        // 已停用的定义没有实体行为，但区块仍可能保留其原始实体数据。
        return state.hasBlockEntity() || (!state.isEmpty() && state.owner().value() instanceof InactiveBlockDefinition);
    }

    private static void removeBlockEntity(CEChunk chunk, BlockPos pos, boolean runPreRemove) {
        BlockEntity entity = chunk.getBlockEntity(pos, false);
        if (entity == null) {
            return;
        }
        if (runPreRemove && EDITED_ENTITY.get() != entity) {
            try {
                entity.preRemove();
            } catch (Throwable t) {
                CraftEngine.instance().logger().warn("Error removing block entity " + entity.getClass().getName(), t);
            }
        }
        chunk.removeBlockEntity(pos);
    }

    private static void updateBlockEntity(CEChunk chunk, BlockPos pos, ImmutableBlockState state) {
        BlockEntity entity = chunk.getBlockEntity(pos, false);
        if (entity == null) {
            chunk.addBlockEntity(new BlockEntity(pos, state));
        } else {
            entity.setBlockState(state);
            if (chunk.isActivated()) {
                chunk.replaceOrCreateTickingBlockEntity(entity);
                chunk.createDynamicBlockEntityRenderer(entity);
            }
        }
    }

    private static void notifyLightChanged(CEChunk chunk, SectionPos section, int x, int y, int z) {
        chunk.world.sectionLightUpdated(SectionPosUtils.calculateAffectedRegions(section.minBlockX() + x, section.minBlockY() + y, section.minBlockZ() + z, 15));
    }
}
