package net.momirealms.craftengine.core.world.chunk;

import ca.spottedleaf.concurrentutil.map.concurrent.longs.ConcurrentChainedLong2ReferenceHashTable;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.momirealms.craftengine.core.block.EmptyBlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.entity.InactiveBlockEntityController;
import net.momirealms.craftengine.core.block.entity.render.ConstantBlockEntityRenderer;
import net.momirealms.craftengine.core.block.entity.render.DynamicBlockEntityRenderer;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElementConfig;
import net.momirealms.craftengine.core.block.entity.render.element.ConstantBlockEntityElement;
import net.momirealms.craftengine.core.block.entity.tick.*;
import net.momirealms.craftengine.core.entity.culling.CullableHolder;
import net.momirealms.craftengine.core.entity.culling.CullingData;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.context.PlayerContext;
import net.momirealms.craftengine.core.plugin.logger.Debugger;
import net.momirealms.craftengine.core.world.*;
import net.momirealms.craftengine.core.world.chunk.serialization.DefaultBlockEntityRendererSerializer;
import net.momirealms.craftengine.core.world.chunk.serialization.DefaultBlockEntitySerializer;
import net.momirealms.sparrow.nbt.ListTag;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.locks.ReentrantReadWriteLock;

public class CEChunk {
    protected static final int DEFAULT_MAP_SIZE = 8;
    public final CEWorld world;
    public final ChunkPos chunkPos;
    protected final CESection[] sections;
    protected final WorldHeight worldHeightAccessor;
    protected final ConcurrentChainedLong2ReferenceHashTable<BlockEntity> blockEntities;  // 从区域线程上访问，也可能被意外访问，尽可能用安全类型
    protected final Map<BlockPos, ReplaceableTickingBlockEntity> tickingSyncBlockEntitiesByPos; // 从区域线程上访问，安全
    protected final Map<BlockPos, ReplaceableTickingBlockEntity> tickingAsyncBlockEntitiesByPos; // 从区域线程上访问，安全
    protected final Map<BlockPos, ConstantBlockEntityRenderer> constantBlockEntityRenderers; // 会从区域线程上读写，异步线程上读取
    protected final Map<BlockPos, DynamicBlockEntityRenderer> dynamicBlockEntityRenderers; // 会从区域线程上读写，异步线程上读取
    protected final ReentrantReadWriteLock renderLock = new ReentrantReadWriteLock();
    protected volatile boolean unsaved;
    protected volatile boolean loaded;
    protected volatile boolean activated;
    protected boolean isEntitiesLoaded;
    @Nullable
    protected Chunk chunkAccess; // LevelChunk

    public CEChunk(CEWorld world, ChunkPos chunkPos) {
        this.world = world;
        this.chunkPos = chunkPos;
        this.worldHeightAccessor = world.worldHeight();
        this.sections = new CESection[this.worldHeightAccessor.getSectionsCount()];
        this.blockEntities = ConcurrentChainedLong2ReferenceHashTable.createWithCapacity(DEFAULT_MAP_SIZE, 0.5f);
        this.constantBlockEntityRenderers = new Object2ObjectOpenHashMap<>(DEFAULT_MAP_SIZE, 0.5f);
        this.dynamicBlockEntityRenderers = new Object2ObjectOpenHashMap<>(DEFAULT_MAP_SIZE, 0.5f);
        this.tickingSyncBlockEntitiesByPos = new Object2ObjectOpenHashMap<>(DEFAULT_MAP_SIZE, 0.5f);
        this.tickingAsyncBlockEntitiesByPos = new Object2ObjectOpenHashMap<>(DEFAULT_MAP_SIZE, 0.5f);
        this.fillEmptySection();
    }

    public CEChunk(CEWorld world, ChunkPos chunkPos, CESection[] sections, @Nullable ListTag blockEntitiesTag, @Nullable ListTag blockEntityRenders) {
        this.world = world;
        this.chunkPos = chunkPos;
        this.worldHeightAccessor = world.worldHeight();
        this.dynamicBlockEntityRenderers = new Object2ObjectOpenHashMap<>(DEFAULT_MAP_SIZE, 0.5f);
        this.tickingSyncBlockEntitiesByPos = new Object2ObjectOpenHashMap<>(DEFAULT_MAP_SIZE, 0.5f);
        this.tickingAsyncBlockEntitiesByPos = new Object2ObjectOpenHashMap<>(DEFAULT_MAP_SIZE, 0.5f);
        int sectionCount = this.worldHeightAccessor.getSectionsCount();
        this.sections = new CESection[sectionCount];
        if (sections != null) {
            for (CESection section : sections) {
                if (section != null) {
                    int index = sectionIndex(section.sectionY);
                    this.sections[index] = section;
                }
            }
        }
        this.fillEmptySection();
        if (blockEntitiesTag != null) {
            this.blockEntities = ConcurrentChainedLong2ReferenceHashTable.createWithCapacity(DEFAULT_MAP_SIZE, 0.5f);
            List<BlockEntity> blockEntities = DefaultBlockEntitySerializer.deserialize(this, blockEntitiesTag);
            for (int i = 0, size = blockEntities.size(); i < size; i++) {
                BlockEntity blockEntity = blockEntities.get(i);
                this.setBlockEntity(blockEntity);
            }
        } else {
            this.blockEntities = ConcurrentChainedLong2ReferenceHashTable.createWithCapacity(DEFAULT_MAP_SIZE, 0.5f);
        }
        if (blockEntityRenders != null) {
            this.constantBlockEntityRenderers = new Object2ObjectOpenHashMap<>(Math.max(blockEntityRenders.size(), DEFAULT_MAP_SIZE), 0.5f);
            List<BlockPos> blockEntityRendererPoses = DefaultBlockEntityRendererSerializer.deserialize(this.chunkPos, blockEntityRenders);
            for (int i = 0, size = blockEntityRendererPoses.size(); i < size; i++) {
                BlockPos pos = blockEntityRendererPoses.get(i);
                this.addConstantBlockEntityRenderer(pos);
            }
        } else {
            this.constantBlockEntityRenderers = new Object2ObjectOpenHashMap<>(DEFAULT_MAP_SIZE, 0.5f);
        }
    }

    @Nullable
    public Chunk chunkAccess() {
        return this.chunkAccess;
    }

    public void setChunkAccess(@Nullable Chunk chunkAccess) {
        this.chunkAccess = chunkAccess;
    }

    public boolean isBlockTicking() {
        return this.isEntitiesLoaded;
    }

    public void spawnBlockEntities(Player player) {
        try {
            this.renderLock.readLock().lock();
            if (Config.enableEntityCulling()) {
                player.addTrackedBlockEntities(this.constantBlockEntityRenderers);
                player.addTrackedDynamicBlockEntities(this.dynamicBlockEntityRenderers);
            } else {
                for (ConstantBlockEntityRenderer renderer : this.constantBlockEntityRenderers.values()) {
                    renderer.show(player);
                }
                for (DynamicBlockEntityRenderer renderer : this.dynamicBlockEntityRenderers.values()) {
                    renderer.show(player);
                }
            }
        } finally {
            this.renderLock.readLock().unlock();
        }
    }

    public void despawnBlockEntities(Player player) {
        try {
            this.renderLock.readLock().lock();
            if (Config.enableEntityCulling()) {
                player.removeTrackedBlockEntities(this.constantBlockEntityRenderers.keySet());
                player.removeTrackedDynamicBlockEntities(this.dynamicBlockEntityRenderers.keySet());
            } else {
                for (ConstantBlockEntityRenderer renderer : this.constantBlockEntityRenderers.values()) {
                    renderer.hide(player);
                }
                for (DynamicBlockEntityRenderer renderer : this.dynamicBlockEntityRenderers.values()) {
                    renderer.hide(player);
                }
            }
        } finally {
            this.renderLock.readLock().unlock();
        }
    }

    public boolean hasConstantBlockEntityRenderer(BlockPos pos) {
        try {
            this.renderLock.readLock().lock();
            return this.constantBlockEntityRenderers.containsKey(pos);
        } finally {
            this.renderLock.readLock().unlock();
        }
    }

    public ConstantBlockEntityRenderer getConstantBlockEntityRenderer(BlockPos pos) {
        try {
            this.renderLock.readLock().lock();
            return this.constantBlockEntityRenderers.get(pos);
        } finally {
            this.renderLock.readLock().unlock();
        }
    }

    public ConstantBlockEntityRenderer addConstantBlockEntityRenderer(BlockPos pos) {
        return this.addConstantBlockEntityRenderer(pos, this.getBlockState(pos), null);
    }

    public ConstantBlockEntityRenderer addConstantBlockEntityRenderer(BlockPos pos, ImmutableBlockState state) {
        return this.addConstantBlockEntityRenderer(pos, state, null);
    }

    public void replaceConstantBlockEntityRenderers(@NotNull Collection<BlockPos> positions) {
        int minX = this.chunkPos.x << 4;
        int minZ = this.chunkPos.z << 4;
        Object2ObjectOpenHashMap<BlockPos, ImmutableBlockState> pending = new Object2ObjectOpenHashMap<>(positions.size());
        for (BlockPos source : positions) {
            BlockPos target = new BlockPos(minX + (source.x & 15), source.y, minZ + (source.z & 15));
            ImmutableBlockState state = this.getBlockState(target);
            if (state.hasConstantBlockEntityRenderer() && state.constantRenderers().length > 0) {
                pending.put(target, state);
            }
        }

        List<BlockPos> existing = this.constantBlockEntityRendererPositions();
        if (existing.isEmpty() && pending.isEmpty()) {
            return;
        }
        try {
            // Reuse elements already tracked at the destination. Only new positions remain in pending.
            for (BlockPos pos : existing) {
                ImmutableBlockState state = pending.remove(pos);
                if (state == null) {
                    this.removeConstantBlockEntityRenderer(pos);
                } else {
                    this.addConstantBlockEntityRenderer(pos, state, this.getConstantBlockEntityRenderer(pos));
                }
            }
            pending.forEach(this::addConstantBlockEntityRenderer);
        } finally {
            this.setUnsaved(true);
        }
    }

    private static void updateBlockEntityVisibility(Player player, ConstantBlockEntityElement before, ConstantBlockEntityElement after) {
        if (before.hasCondition() || after.hasCondition()) {
            PlayerContext context = player.constantContext();
            boolean previousCanSee = before.canSee(context);
            boolean afterCanSee = after.canSee(context);
            if (previousCanSee && afterCanSee) {
                after.update(player);
            } else if (previousCanSee) {
                after.hide(player);
            } else if (afterCanSee) {
                after.show(player);
            }
        } else {
            after.update(player);
        }
    }

    @Nullable
    private static CullingData createBlockEntityCullingData(ImmutableBlockState state, BlockPos pos) {
        CullingData data = state.cullingData();
        if (data == null) {
            return null;
        }
        return new CullingData(data.aabb.move(pos), data.maxDistance, data.aabbExpansion, data.rayTracing);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public ConstantBlockEntityRenderer addConstantBlockEntityRenderer(BlockPos pos, ImmutableBlockState state, @Nullable ConstantBlockEntityRenderer previous) {
        BlockEntityElementConfig<? extends ConstantBlockEntityElement>[] renderers = state.constantRenderers();
        if (renderers != null && renderers.length > 0) {
            ConstantBlockEntityElement[] elements = new ConstantBlockEntityElement[renderers.length];
            ConstantBlockEntityRenderer renderer = new ConstantBlockEntityRenderer(
                    elements,
                    createBlockEntityCullingData(state, pos)
            );
            List<Player> trackedBy = getTrackedBy();
            boolean hasTrackedBy = trackedBy != null && !trackedBy.isEmpty();
            // 处理旧到新的转换
            if (previous != null) {
                // 由于entity-render的体量基本都很小，所以考虑一个特殊情况，即前后都是1个renderer，对此情况进行简化和优化
                ConstantBlockEntityElement[] previousElements = previous.elements().clone();

                /*
                 *
                 * 1 对 1，命中率最高
                 *
                 */
                if (previousElements.length == 1 && renderers.length == 1) {
                    ConstantBlockEntityElement previousElement = previousElements[0];
                    BlockEntityElementConfig<? extends BlockEntityElement> config = renderers[0];
                    outer: {
                        if (previousElement.supportsTransform() && config.elementClass().isInstance(previousElement)) {
                            ConstantBlockEntityElement element = ((BlockEntityElementConfig) config).create(this, pos, previousElement);
                            if (element != null) {
                                elements[0] = element;
                                if (hasTrackedBy) {
                                    for (Player player : trackedBy) {
                                        // 如果启用剔除，则暂时保留原先可见度，因为大概率可见度不发生变化
                                        if (Config.enableEntityCulling()) {
                                            CullableHolder holder = player.getTrackedBlockEntity(pos);
                                            if (holder == null || holder.isShown) {
                                                updateBlockEntityVisibility(player, previousElement, element);
                                            }
                                            if (holder != null) {
                                                holder.replace(player, renderer);
                                            } else {
                                                player.addTrackedBlockEntity(pos, renderer);
                                            }
                                        } else {
                                            updateBlockEntityVisibility(player, previousElement, element);
                                        }
                                    }
                                }
                                break outer;
                            }
                        }
                        ConstantBlockEntityElement element = config.create(this, pos);
                        elements[0] = element;
                        if (hasTrackedBy) {
                            for (Player player : trackedBy) {
                                if (Config.enableEntityCulling()) {
                                    CullableHolder holder = player.getTrackedBlockEntity(pos);
                                    if (holder != null) {
                                        if (holder.isShown) {
                                            previousElement.hide(player);
                                            element.show(player);
                                        }
                                        holder.replace(player, renderer);
                                    } else {
                                        player.addTrackedBlockEntity(pos, renderer);
                                    }
                                } else {
                                    previousElement.hide(player);
                                    element.show(player);
                                }
                            }
                        }
                    }
                }
                /*
                 *
                 * 1 对 多, 多 对 多
                 *
                 */
                else {

                    CullableHolder[] previousObjects = hasTrackedBy ? new CullableHolder[trackedBy.size()] : null;
                    if (hasTrackedBy) {
                        for (int j = 0; j < previousObjects.length; j++) {
                            previousObjects[j] = trackedBy.get(j).getTrackedBlockEntity(pos);
                        }
                    }

                    boolean[] transformed = new boolean[renderers.length];

                    outer: for (int i = 0; i < elements.length; i++) {
                        BlockEntityElementConfig<? extends ConstantBlockEntityElement> config = renderers[i];
                        /*
                         * 严格可变换部分
                         */
                        for (int j = 0; j < previousElements.length; j++) {
                            ConstantBlockEntityElement previousElement = previousElements[j];
                            if (previousElement != null && previousElement.supportsTransform() && config.elementClass().isInstance(previousElement)) {
                                ConstantBlockEntityElement newElement = ((BlockEntityElementConfig) config).createExact(this, pos, previousElement);
                                if (newElement != null) {
                                    previousElements[j] = null;
                                    transformed[i] = true;
                                    elements[i] = newElement;
                                    if (hasTrackedBy) {
                                        for (int k = 0; k < trackedBy.size(); k++) {
                                            Player player = trackedBy.get(k);
                                            CullableHolder cullableObject = previousObjects[k];
                                            if (cullableObject == null || cullableObject.isShown) {
                                                updateBlockEntityVisibility(player, previousElement, newElement);
                                            }
                                        }
                                    }
                                    continue outer;
                                }
                            }
                        }
                    }

                    outer: for (int i = 0; i < elements.length; i++) {
                        BlockEntityElementConfig<? extends ConstantBlockEntityElement> config = renderers[i];
                        if (transformed[i]) continue;

                        /*
                         * 可变换部分
                         */
                        for (int j = 0; j < previousElements.length; j++) {
                            ConstantBlockEntityElement previousElement = previousElements[j];
                            if (previousElement != null && previousElement.supportsTransform() && config.elementClass().isInstance(previousElement)) {
                                ConstantBlockEntityElement newElement = ((BlockEntityElementConfig) config).create(this, pos, previousElement);
                                if (newElement != null) {
                                    previousElements[j] = null;
                                    elements[i] = newElement;
                                    if (hasTrackedBy) {
                                        for (int k = 0; k < trackedBy.size(); k++) {
                                            Player player = trackedBy.get(k);
                                            CullableHolder cullableObject = previousObjects[k];
                                            if (cullableObject == null || cullableObject.isShown) {
                                                updateBlockEntityVisibility(player, previousElement, newElement);
                                            }
                                        }
                                    }
                                    continue outer;
                                }
                            }
                        }
                        /*
                         * 不可变换的直接生成
                         */
                        ConstantBlockEntityElement newElement = config.create(this, pos);
                        elements[i] = newElement;
                        if (hasTrackedBy) {
                            for (int k = 0; k < trackedBy.size(); k++) {
                                Player player = trackedBy.get(k);
                                CullableHolder cullableObject = previousObjects[k];
                                if (cullableObject == null || cullableObject.isShown) {
                                    newElement.show(player);
                                }
                            }
                        }
                    }


                    if (hasTrackedBy) {
                        /*
                         * 未能完成变化的，需要直接删除
                         */
                        for (int i = 0; i < previousElements.length; i++) {
                            BlockEntityElement previousElement = previousElements[i];
                            if (previousElement != null) {
                                for (Player player : trackedBy) {
                                    previousElement.hide(player);
                                }
                            }
                        }
                        // 添加 track
                        for (int i = 0; i < previousObjects.length; i++) {
                            CullableHolder previousHolder = previousObjects[i];
                            if (previousHolder != null) {
                                previousHolder.replace(trackedBy.get(i), renderer);
                            } else {
                                if (Config.enableEntityCulling()) {
                                    trackedBy.get(i).addTrackedBlockEntity(pos, renderer);
                                }
                            }
                        }
                    }
                }
            } else {
                /*
                 *
                 * 全新方块实体
                 *
                 */
                for (int i = 0; i < elements.length; i++) {
                    elements[i] = renderers[i].create(this, pos);
                }
                if (hasTrackedBy) {
                    for (Player player : trackedBy) {
                        if (Config.enableEntityCulling()) {
                            player.addTrackedBlockEntity(pos, renderer);
                        } else {
                            renderer.show(player);
                        }
                    }
                }
            }
            try {
                this.renderLock.writeLock().lock();
                this.constantBlockEntityRenderers.put(pos, renderer);
                return renderer;
            } finally {
                this.renderLock.writeLock().unlock();
            }
        }
        return null;
    }

    @Nullable
    public ConstantBlockEntityRenderer removeConstantBlockEntityRenderer(BlockPos pos) {
        return this.removeConstantBlockEntityRenderer(pos, true);
    }

    @Nullable
    public ConstantBlockEntityRenderer removeConstantBlockEntityRenderer(BlockPos pos, boolean hide) {
        try {
            this.renderLock.writeLock().lock();
            ConstantBlockEntityRenderer removed = this.constantBlockEntityRenderers.remove(pos);
            if (removed != null) {
                if (hide) {
                    if (Config.enableEntityCulling()) {
                        for (Player player : getTrackedBy()) {
                            player.removeTrackedBlockEntities(pos);
                        }
                    } else {
                        for (Player player : getTrackedBy()) {
                            removed.hide(player);
                        }
                    }
                }
            }
            return removed;
        } finally {
            this.renderLock.writeLock().unlock();
        }
    }

    private void removeDynamicBlockEntityRenderer(BlockPos pos) {
        try {
            this.renderLock.writeLock().lock();
            DynamicBlockEntityRenderer renderer = this.dynamicBlockEntityRenderers.remove(pos);
            if (renderer != null) {
                if (Config.enableEntityCulling()) {
                    for (Player player : getTrackedBy()) {
                        player.removeTrackedDynamicBlockEntity(pos);
                    }
                } else {
                    for (Player player : getTrackedBy()) {
                        renderer.hide(player);
                    }
                }
            }
        } finally {
            this.renderLock.writeLock().unlock();
        }
    }

    public void addBlockEntity(BlockEntity blockEntity) {
        this.setBlockEntity(blockEntity);
        if (this.activated) {
            try {
                blockEntity.controller.onLoad();
            } catch (Throwable t) {
                CraftEngine.instance().logger().warn("Failed to load block entity " + blockEntity.blockState + " at " + world.name() + " " + blockEntity.pos, t);
            }
            this.replaceOrCreateTickingBlockEntity(blockEntity);
            this.createDynamicBlockEntityRenderer(blockEntity);
        }
    }

    public void removeBlockEntity(BlockPos blockPos) {
        BlockEntity blockEntity = this.blockEntities.remove(blockPos.asLong());
        if (blockEntity != null) {
            // 与 onLoad 成对：只有区块处于激活状态（即触发过 onLoad）时才触发 onUnload
            if (this.activated) {
                try {
                    blockEntity.controller.onUnload();
                } catch (Throwable t) {
                    CraftEngine.instance().logger().warn("Failed to unload block entity " + blockEntity.blockState + " at " + world.name() + " " + blockEntity.pos, t);
                }
            }
            blockEntity.setValid(false);
    }
        this.removeBlockEntityTicker(blockPos);
        this.removeDynamicBlockEntityRenderer(blockPos);
    }

    public List<Player> getTrackedBy() {
        return this.world.world.getTrackedBy(this.chunkPos);
    }

    public void activateAllBlockEntities() {
        if (this.activated) return;
        if (!this.blockEntities.isEmpty()) {
            // onLoad may query neighbors. Restore all cached entities before a lookup
            // can mistake a not-yet-activated neighbor for an invalid entity and remove it.
            for (BlockEntity blockEntity : this.blockEntities.values()) {
                blockEntity.setValid(true);
            }
            for (BlockEntity blockEntity : this.blockEntities.values()) {
                this.createDynamicBlockEntityRenderer(blockEntity);
                try {
                    blockEntity.controller.onLoad();
                } catch (Throwable t) {
                    CraftEngine.instance().logger().warn("Failed to load block entity " + blockEntity.blockState + " at " + world.name() + " " + blockEntity.pos, t);
                }
            }
        }
        // Renderer maps are only mutated by the owning region thread.
        if (!this.constantBlockEntityRenderers.isEmpty()) {
            try {
                this.renderLock.readLock().lock();
                for (ConstantBlockEntityRenderer renderer : this.constantBlockEntityRenderers.values()) {
                    renderer.activate();
                }
            } finally {
                this.renderLock.readLock().unlock();
            }
        }
        this.activated = true;
        // Publish tickers only after every controller has finished onLoad.
        for (BlockEntity blockEntity : this.blockEntities.values()) {
            this.replaceOrCreateTickingBlockEntity(blockEntity);
        }
        this.world.chunkLoadSubscriptions().onChunkLoad(this.chunkPos.longKey);
    }

    public void deactivateAllBlockEntities() {
        if (!this.activated) return;
        this.blockEntities.values().forEach(e -> {
            e.setValid(false);
            try {
                e.controller.onUnload();
            } catch (Throwable t) {
                CraftEngine.instance().logger().warn("Failed to unload block entity " + e.blockState + " at " + world.name() + " " + e.pos, t);
            }
        });

        if (!CraftEngine.instance().isStopping()) {
            try {
                this.renderLock.readLock().lock();
                this.constantBlockEntityRenderers.values().forEach(ConstantBlockEntityRenderer::deactivate);
                this.dynamicBlockEntityRenderers.values().forEach(DynamicBlockEntityRenderer::deactivate);
            } finally {
                this.renderLock.readLock().unlock();
            }
        }
        try {
            this.renderLock.writeLock().lock();
            this.dynamicBlockEntityRenderers.clear();
        } finally {
            this.renderLock.writeLock().unlock();
        }
        this.tickingSyncBlockEntitiesByPos.values().forEach((ticker) -> ticker.setTicker(DummyTickingBlockEntity.INSTANCE));
        this.tickingSyncBlockEntitiesByPos.clear();
        this.tickingAsyncBlockEntitiesByPos.values().forEach((ticker) -> ticker.setTicker(DummyTickingBlockEntity.INSTANCE));
        this.tickingAsyncBlockEntitiesByPos.clear();
        this.activated = false;
        this.world.chunkLoadSubscriptions().onChunkUnload(this.chunkPos.longKey);
    }

    public void replaceOrCreateTickingBlockEntity(BlockEntity blockEntity) {
        if (!this.activated) return;
        ImmutableBlockState blockState = blockEntity.blockState();
        BlockEntityController controller = blockEntity.controller;
        BlockEntityTicker<BlockEntityController> syncTicker = controller.createBlockEntityTicker(this.world, blockState);
        if (syncTicker != null) {
            this.tickingSyncBlockEntitiesByPos.compute(blockEntity.pos(), ((pos, previousTicker) -> {
                TickingBlockEntity newTicker = new DefaultTickingBlockEntity<>(this, blockEntity, syncTicker);
                if (previousTicker != null) {
                    previousTicker.setTicker(newTicker);
                    return previousTicker;
                } else {
                    ReplaceableTickingBlockEntity replaceableTicker = new ReplaceableTickingBlockEntity(newTicker);
                    this.world.addSyncBlockEntityTicker(replaceableTicker);
                    return replaceableTicker;
                }
            }));
        } else if (!this.tickingSyncBlockEntitiesByPos.isEmpty()) {
            this.removeSyncBlockEntityTicker(blockEntity.pos());
        }
        BlockEntityTicker<BlockEntityController> asyncTicker = controller.createAsyncBlockEntityTicker(this.world, blockState);
        if (asyncTicker != null) {
            this.tickingAsyncBlockEntitiesByPos.compute(blockEntity.pos(), ((pos, previousTicker) -> {
                TickingBlockEntity newTicker = new DefaultTickingBlockEntity<>(this, blockEntity, asyncTicker);
                if (previousTicker != null) {
                    previousTicker.setTicker(newTicker);
                    return previousTicker;
                } else {
                    ReplaceableTickingBlockEntity replaceableTicker = new ReplaceableTickingBlockEntity(newTicker);
                    this.world.addAsyncBlockEntityTicker(replaceableTicker);
                    return replaceableTicker;
                }
            }));
        } else if (!this.tickingAsyncBlockEntitiesByPos.isEmpty()) {
            this.removeAsyncBlockEntityTicker(blockEntity.pos());
        }
    }

    public <T extends BlockEntity> void createDynamicBlockEntityRenderer(T blockEntity) {
        DynamicBlockEntityRenderer renderer = blockEntity.dynamicRenderer();
        if (renderer != null) {
            renderer.setCullingData(createBlockEntityCullingData(blockEntity.blockState(), blockEntity.pos()));
            DynamicBlockEntityRenderer previous;
            try {
                this.renderLock.writeLock().lock();
                previous = this.dynamicBlockEntityRenderers.put(blockEntity.pos(), renderer);
                renderer.activate();
            } finally {
                this.renderLock.writeLock().unlock();
            }
            if (previous != null) {
                if (previous == renderer) {
                    return;
                }
                if (Config.enableEntityCulling()) {
                    for (Player player : getTrackedBy()) {
                        CullableHolder holder = player.getTrackedDynamicBlockEntity(blockEntity.pos());
                        if (holder != null) {
                            if (holder.isShown) {
                                previous.hide(player);
                                renderer.show(player);
                            }
                            holder.replace(player, renderer);
                            holder.setForceVisible(player, renderer.initialForceVisible(player));
                        } else {
                            player.addTrackedDynamicBlockEntity(blockEntity.pos(), renderer);
                        }
                    }
                } else {
                    for (Player player : getTrackedBy()) {
                        previous.hide(player);
                        renderer.show(player);
                    }
                }
                previous.deactivate();
            } else {
                if (Config.enableEntityCulling()) {
                    for (Player player : getTrackedBy()) {
                        player.addTrackedDynamicBlockEntity(blockEntity.pos(), renderer);
                    }
                } else {
                    for (Player player : getTrackedBy()) {
                        renderer.show(player);
                    }
                }
            }
        } else if (!this.dynamicBlockEntityRenderers.isEmpty()) {
            this.removeDynamicBlockEntityRenderer(blockEntity.pos());
        }
    }

    @Nullable
    public Boolean isSyncBlockEntitySleeping(BlockPos pos) {
        ReplaceableTickingBlockEntity ticker = this.tickingSyncBlockEntitiesByPos.get(pos);
        return ticker == null ? null : ticker.isSleeping();
    }

    @Nullable
    public Boolean isAsyncBlockEntitySleeping(BlockPos pos) {
        ReplaceableTickingBlockEntity ticker = this.tickingAsyncBlockEntitiesByPos.get(pos);
        return ticker == null ? null : ticker.isSleeping();
    }

    protected void removeSyncBlockEntityTicker(BlockPos pos) {
        ReplaceableTickingBlockEntity e1 = this.tickingSyncBlockEntitiesByPos.remove(pos);
        if (e1 != null) {
            e1.setTicker(DummyTickingBlockEntity.INSTANCE);
        }
    }

    protected void removeAsyncBlockEntityTicker(BlockPos pos) {
        ReplaceableTickingBlockEntity e2 = this.tickingAsyncBlockEntitiesByPos.remove(pos);
        if (e2 != null) {
            e2.setTicker(DummyTickingBlockEntity.INSTANCE);
        }
    }

    protected void removeBlockEntityTicker(BlockPos pos) {
        removeSyncBlockEntityTicker(pos);
        removeAsyncBlockEntityTicker(pos);
    }

    public void setBlockEntity(BlockEntity blockEntity) {
        BlockPos pos = blockEntity.pos();
        ImmutableBlockState blockState = this.getBlockState(pos);
        if (!blockState.hasBlockEntity() && !(blockEntity.controller instanceof InactiveBlockEntityController)) {
            Debugger.BLOCK.debug(() -> "Failed to add invalid block entity " + blockEntity.saveAsTag() + " at " + pos);
            return;
        }
        // 设置方块实体所在世界
        blockEntity.setWorld(this.world);
        blockEntity.setValid(true);
        BlockEntity previous = this.blockEntities.put(pos.asLong(), blockEntity);
        // 标记旧的方块实体无效
        if (previous != null && previous != blockEntity) {
            previous.setValid(false);
        }
    }

    @Nullable
    public BlockEntity getBlockEntity(BlockPos pos, boolean create) {
        return this.getBlockEntity(pos.asLong(), create ? pos : null);
    }

    @Nullable
    public BlockEntity getBlockEntity(long packedPos) {
        return this.getBlockEntity(packedPos, null);
    }

    @Nullable
    private BlockEntity getBlockEntity(long packedPos, @Nullable BlockPos createAt) {
        BlockEntity blockEntity = this.blockEntities.get(packedPos);
        if (blockEntity != null && !blockEntity.isValid()) {
            this.blockEntities.remove(packedPos);
            return null;
        }
        if (blockEntity == null && createAt != null) {
            blockEntity = this.createBlockEntity(createAt);
            if (blockEntity != null) {
                this.addBlockEntity(blockEntity);
            }
        }
        return blockEntity;
    }

    private BlockEntity createBlockEntity(BlockPos pos) {
        ImmutableBlockState blockState = this.getBlockState(pos);
        if (!blockState.hasBlockEntity()) {
            return null;
        }
        return new BlockEntity(pos, blockState);
    }

    public Collection<BlockEntity> blockEntities() {
        return Collections.unmodifiableCollection(this.blockEntities.values());
    }

    public boolean isUnsaved() {
        return this.unsaved;
    }

    public void setUnsaved(boolean unsaved) {
        this.unsaved = unsaved;
    }

    public boolean isEmpty() {
        if (!this.blockEntities.isEmpty()) return false;
        for (CESection section : this.sections) {
            if (section != null && !section.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private void fillEmptySection() {
        for (int i = 0; i < this.sections.length; ++i) {
            if (this.sections[i] == null) {
                this.sections[i] = new CESection(this.world.worldHeight().getSectionYFromSectionIndex(i),
                        new PalettedContainer<>(null, EmptyBlockDefinition.STATE, PalettedContainer.PaletteProvider.CUSTOM_BLOCK_STATE));
            }
        }
    }

    public void setBlockState(BlockPos pos, ImmutableBlockState state) {
        this.setBlockState(pos.x(), pos.y(), pos.z(), state);
    }

    public void setBlockState(int x, int y, int z, ImmutableBlockState state) {
        int index = sectionIndex(SectionPos.blockToSectionCoord(y));
        CESection section = this.sections[index];
        if (section == null) {
            return;
        }
        ImmutableBlockState previous = section.setBlockState((y & 15) << 8 | (z & 15) << 4 | x & 15, state);
        if (previous != state) {
            setUnsaved(true);
        }
    }

    @NotNull
    public ImmutableBlockState getBlockState(BlockPos pos) {
        return getBlockState(pos.x, pos.y, pos.z);
    }

    @NotNull
    public ImmutableBlockState getBlockState(int x, int y, int z) {
        int index = sectionIndex(SectionPos.blockToSectionCoord(y));
        CESection section = this.sections[index];
        if (section == null) {
            return EmptyBlockDefinition.STATE;
        }
        return section.getBlockState((y & 15) << 8 | (z & 15) << 4 | x & 15);
    }

    @Nullable
    public CESection sectionByIndex(int index) {
        return this.sections[index];
    }

    @NotNull
    public CESection sectionById(int sectionId) {
        return this.sections[sectionIndex(sectionId)];
    }

    public void setSection(@NotNull CESection section) {
        this.sections[this.sectionIndex(section.sectionY)] = section;
        this.setUnsaved(true);
    }

    public void setSections(@NotNull CESection[] sections) {
        if (sections.length == 0) {
            return;
        }
        for (CESection section : sections) {
            Objects.checkIndex(this.sectionIndex(section.sectionY), this.sections.length);
        }
        this.replaceSections(sections);
    }

    protected void replaceSections(CESection[] sections) {
        for (CESection section : sections) {
            this.sections[this.sectionIndex(section.sectionY)] = section;
        }
        this.setUnsaved(true);
    }

    public int sectionIndex(int sectionId) {
        return sectionId - this.worldHeightAccessor.getMinSection();
    }

    public int sectionY(int sectionIndex) {
        return sectionIndex + this.worldHeightAccessor.getMinSection();
    }

    @NotNull
    public CEWorld world() {
        return this.world;
    }

    @NotNull
    public ChunkPos chunkPos() {
        return this.chunkPos;
    }

    @NotNull
    public CESection[] sections() {
        return this.sections;
    }

    /**
     * CE 的实体恢复阶段标记：家具批量加载完成或已有区块启动扫描时设为 true，unload 时清除。
     * 不等同于 Bukkit 的实体磁盘加载状态，更不能据此判断 Paper 是否正在禁止实体增删。
     */
    public boolean isEntitiesLoaded() {
        return this.isEntitiesLoaded;
    }

    public void setEntitiesLoaded(boolean entitiesLoaded) {
        this.isEntitiesLoaded = entitiesLoaded;
    }

    public boolean isLoaded() {
        return this.loaded;
    }

    public void load() {
        if (this.loaded) return;
        this.world.addLoadedChunk(this);
        this.loaded = true;
    }

    public void unload() {
        if (!this.loaded) return;
        this.world.removeLoadedChunk(this);
        this.loaded = false;
        this.isEntitiesLoaded = false;
    }

    public boolean isActivated() {
        return this.activated;
    }

    public List<BlockPos> constantBlockEntityRendererPositions() {
        try {
            this.renderLock.readLock().lock();
            return new ObjectArrayList<>(this.constantBlockEntityRenderers.keySet());
        } finally {
            this.renderLock.readLock().unlock();
        }
    }
}
