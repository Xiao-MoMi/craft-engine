package net.momirealms.craftengine.bukkit.compatibility.worldedit;

import com.fastasyncworldedit.bukkit.adapter.BukkitBlockMaterial;
import com.fastasyncworldedit.bukkit.adapter.CachedBukkitAdapter;
import com.fastasyncworldedit.bukkit.adapter.FaweAdapter;
import com.fastasyncworldedit.core.Fawe;
import com.fastasyncworldedit.core.FaweVersion;
import com.fastasyncworldedit.core.configuration.Settings;
import com.fastasyncworldedit.core.extent.HistoryExtent;
import com.fastasyncworldedit.core.history.changeset.AbstractChangeSet;
import com.fastasyncworldedit.core.nbt.FaweCompoundTag;
import com.fastasyncworldedit.core.queue.IQueueExtent;
import com.fastasyncworldedit.core.util.ExtentTraverser;
import com.fastasyncworldedit.core.util.TaskManager;
import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.bukkit.WorldEditPlugin;
import com.sk89q.worldedit.event.extent.EditSessionEvent;
import com.sk89q.worldedit.extent.AbstractDelegateExtent;
import com.sk89q.worldedit.extent.Extent;
import com.sk89q.worldedit.function.operation.Operation;
import com.sk89q.worldedit.function.operation.Operations;
import com.sk89q.worldedit.function.pattern.Pattern;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.util.eventbus.Subscribe;
import com.sk89q.worldedit.world.block.BaseBlock;
import com.sk89q.worldedit.world.block.BlockState;
import com.sk89q.worldedit.world.block.BlockStateHolder;
import com.sk89q.worldedit.world.block.BlockTypesCache;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.bukkit.block.BukkitBlockManager;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.plugin.injector.WorldStorageInjector;
import net.momirealms.craftengine.bukkit.world.BukkitWorld;
import net.momirealms.craftengine.bukkit.world.BukkitWorldManager;
import net.momirealms.craftengine.core.block.DelegatingBlockState;
import net.momirealms.craftengine.core.block.EmptyBlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.world.SectionPos;
import net.momirealms.craftengine.core.world.chunk.CEChunk;
import net.momirealms.craftengine.core.world.chunk.CESection;
import net.momirealms.craftengine.core.world.chunk.InjectedStorage;
import net.momirealms.craftengine.core.world.chunk.storage.WorldDataStorage;
import net.momirealms.craftengine.proxy.minecraft.world.level.chunk.LevelChunkSectionProxy;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.enginehub.linbus.tree.LinCompoundTag;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

class FastAsyncWorldEditDelegate extends AbstractDelegateExtent {
    private static final int MAX_FAWE_STATES = Character.MAX_VALUE + 1;
    private static int[] stateIds;
    @Nullable
    private static volatile ImmutableBlockState[] sectionStates;
    private static boolean trimLastChunk;
    final BukkitWorld world;
    @Nullable
    private final FaweChunkProcessor processor;
    @Nullable
    private RuntimeException failure;

    FastAsyncWorldEditDelegate(Extent extent, BukkitWorld world, @Nullable IQueueExtent<?> queue) {
        super(extent);
        this.world = world;
        if (queue == null) {
            this.processor = null;
        } else {
            this.processor = new FaweChunkProcessor(this, trimLastChunk ? queue : null);
            queue.addProcessor(this.processor);
            queue.addPostProcessor(this.processor);
        }
    }

    @SuppressWarnings("UnstableApiUsage")
    static void init() {
        if (!(WorldEditPlugin.getInstance().getBukkitImplAdapter() instanceof FaweAdapter<?, ?> adapter)) {
            CraftEngine.instance().logger().warn("FAWE integration requires a Paper adapter");
            return;
        }
        FaweVersion version = Fawe.instance().getVersion();
        int[] semver = version == null ? null : version.semver;
        trimLastChunk = semver != null && semver[0] == 2 && semver[1] < 15;
        if (semver != null && semver[0] == 2 && semver[1] == 13 && semver[2] == 0) {
            if (Locale.SIMPLIFIED_CHINESE.equals(Locale.getDefault())) {
                CraftEngine.instance().logger().warn("FAWE 2.13.0 在同一编辑会话中切换或清除掩码可能无效，建议升级到 2.13.1 或更高版本。");
            } else {
                CraftEngine.instance().logger().warn("FAWE 2.13.0 may fail to replace or clear a mask in the same edit session. Update to 2.13.1 or later.");
            }
        }
        try {
            Method mapping = CachedBukkitAdapter.class.getDeclaredMethod("getOrdinalToIbdID");
            mapping.setAccessible(true);
            int[] registered = (int[]) mapping.invoke(adapter);
            stateIds = new int[registered.length];
            Arrays.fill(stateIds, -1);
            List<BlockState> customStates = new ArrayList<>();
            for (BlockState state : BlockTypesCache.states) {
                if (state != null && state.getBlockType().id().startsWith("craftengine:custom_")) {
                    int ordinal = state.getOrdinal();
                    stateIds[ordinal] = registered[ordinal];
                    customStates.add(state);
                }
            }
            warnIfStateLimitExceeded(customStates.size());
            Field tile = BukkitBlockMaterial.class.getDeclaredField("tile");
            tile.setAccessible(true);
            Integration integration = new Integration(tile, customStates.toArray(BlockState[]::new));
            Bukkit.getPluginManager().registerEvents(integration, BukkitCraftEngine.instance().javaPlugin());
            WorldEdit.getInstance().getEventBus().register(integration);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot initialize FAWE block state adapter", e);
        }
    }

    private static void warnIfStateLimitExceeded(int customStates) {
        int total = BlockTypesCache.states.length;
        if (total <= MAX_FAWE_STATES) {
            return;
        }
        // FAWE 的队列和剪贴板用 char 保存状态编号，原版、其他插件和 FAWE 的保留位都要计入上限
        int otherStates = total - customStates;
        int limit = MAX_FAWE_STATES - otherStates;
        if (Locale.SIMPLIFIED_CHINESE.equals(Locale.getDefault())) {
            String warning = "FAWE 注册了 " + total + " 个方块状态，超过 16 位编号可容纳的 " + MAX_FAWE_STATES + " 个状态，复制粘贴可能改变原版或自定义方块的种类。";
            if (limit < 0) {
                CraftEngine.instance().logger().warn(warning + "非 CE 方块状态已超限，请减少其他插件注册的方块状态。");
            } else {
                CraftEngine.instance().logger().warn(warning + "请将 config.yml 中的 block.serverside-blocks 从 " + customStates + " 降至 " + limit + " 或以下，重启服务器后重新复制。");
            }
        } else {
            String warning = "FAWE registered " + total + " block states, exceeding its 16-bit capacity of " + MAX_FAWE_STATES + ". Copying and pasting may change vanilla or custom blocks. ";
            if (limit < 0) {
                CraftEngine.instance().logger().warn(warning + "Non-CE states alone exceed the limit. Reduce the number of states registered by other plugins.");
            } else {
                CraftEngine.instance().logger().warn(warning + "Reduce block.serverside-blocks in config.yml from " + customStates + " to " + limit + " or less, restart the server and copy the selection again.");
            }
        }
    }

    @Nullable
    static ImmutableBlockState customState(int ordinal) {
        int id = stateIds[ordinal];
        return id < 0 ? null : BukkitBlockManager.instance().getImmutableBlockState(id);
    }

    static boolean isCustomOrdinal(int ordinal) {
        return stateIds[ordinal] >= 0;
    }

    @Nullable
    static ImmutableBlockState[] sectionStates() {
        return CraftEngine.instance().isReloading() ? null : sectionStates;
    }

    static InjectedStorage bindSection(CEChunk chunk, Object[] sections, int index) {
        CESection section = chunk.sections()[index];
        Object nativeSection = sections[index];
        InjectedStorage holder = WorldStorageInjector.getInjectedStorage(nativeSection);
        if (holder != null && holder.isActive() && holder.chunk() == chunk && holder.section() == section) {
            return holder;
        }
        SectionPos pos = new SectionPos(chunk.chunkPos.x, section.sectionY, chunk.chunkPos.z);
        WorldStorageInjector.inject(nativeSection, section, chunk, pos, replacement -> sections[index] = replacement);
        return WorldStorageInjector.getInjectedStorage(sections[index]);
    }

    private static void recordEntity(AbstractChangeSet history, CEChunk chunk, BlockPos pos, boolean created) {
        BlockEntity entity = chunk.getBlockEntity(pos, false);
        if (entity == null) {
            return;
        }
        FaweCompoundTag snapshot = FaweCompoundTag.of(WorldEditBlockEntityData.snapshot(entity));
        synchronized (history) {
            if (created) {
                history.addTileCreate(snapshot);
            } else {
                history.addTileRemove(snapshot);
            }
        }
    }

    @Override
    public <B extends BlockStateHolder<B>> int setBlocks(Region region, B block) {
        if (block instanceof BaseBlock base && WorldEditBlockEntityData.isSnapshot(base.getNbt())) {
            // FAWE 的固定方块重载会跳过状态相同的位置，Pattern 重载仍可批量替换库存。
            return super.setBlocks(region, (Pattern) base);
        }
        return super.setBlocks(region, block);
    }

    @Override
    public BaseBlock getFullBlock(BlockVector3 pos) {
        return this.withSnapshot(super.getFullBlock(pos), pos.x(), pos.y(), pos.z());
    }

    @Override
    public BaseBlock getFullBlock(int x, int y, int z) {
        return this.withSnapshot(super.getFullBlock(x, y, z), x, y, z);
    }

    private BaseBlock withSnapshot(BaseBlock block, int x, int y, int z) {
        ImmutableBlockState state = customState(block.getOrdinal());
        if (state == null || !state.hasBlockEntity()) {
            return block;
        }
        int chunkX = x >> 4;
        int chunkZ = z >> 4;
        return this.onOwner(chunkX, chunkZ, () -> {
            CEChunk chunk = this.loadedChunk(chunkX, chunkZ);
            BlockEntity entity = chunk.getBlockEntity(BlockPos.asLong(x, y, z));
            if (entity == null || entity.blockState().owner() != state.owner()) {
                return block;
            }
            return block.toBaseBlock(WorldEditBlockEntityData.snapshot(entity));
        });
    }

    CEChunk loadedChunk(int chunkX, int chunkZ) {
        CEWorld storageWorld = this.world.storageWorld();
        CEChunk chunk = storageWorld.getChunkAtIfLoaded(chunkX, chunkZ);
        if (chunk == null || chunk.chunkAccess() == null) {
            // The normal chunk load binds its real ChunkAccess, including its PDC, before use.
            this.world.bukkitWorld().getChunkAt(chunkX, chunkZ);
            chunk = storageWorld.getChunkAtIfLoaded(chunkX, chunkZ);
            if (chunk == null || chunk.chunkAccess() == null) {
                throw new IllegalStateException("CraftEngine chunk unavailable in " + this.world.name() + " at " + chunkX + ", " + chunkZ);
            }
        }
        return chunk;
    }

    boolean ownsChunk(int x, int z) {
        return VersionHelper.hasFoliaPatch ? Bukkit.isOwnedByCurrentRegion(this.world.bukkitWorld(), x, z) : Bukkit.isPrimaryThread();
    }

    <T> T onOwner(int x, int z, Supplier<T> task) {
        if (this.ownsChunk(x, z)) {
            return task.get();
        }
        if (!VersionHelper.hasFoliaPatch) {
            return TaskManager.taskManager().sync(task);
        }
        return CompletableFuture.supplyAsync(task, command -> CraftEngine.instance().scheduler().platform().run(command, this.world, x, z)).join();
    }

    @Override
    public Extent enableHistory(AbstractChangeSet history) {
        if (this.processor != null) {
            this.processor.history = history;
        }
        return super.enableHistory(history);
    }

    @Override
    public Extent disableHistory() {
        if (this.processor != null) {
            this.processor.history = null;
        }
        return super.disableHistory();
    }

    @Nullable
    @Override
    public Operation commit() {
        try {
            Operations.completeBlindly(super.commit());
        } catch (RuntimeException e) {
            this.recordFailure(e);
        }
        try {
            this.finishChanges();
        } catch (RuntimeException e) {
            this.recordFailure(e);
        }
        this.throwIfFailed();
        return null;
    }

    final synchronized void recordFailure(RuntimeException cause) {
        if (this.failure == null) {
            this.failure = cause;
        } else if (this.failure != cause) {
            this.failure.addSuppressed(cause);
        }
    }

    final synchronized boolean hasFailed() {
        return this.failure != null;
    }

    private synchronized void throwIfFailed() {
        if (this.failure != null) {
            RuntimeException cause = this.failure;
            this.failure = null;
            throw cause;
        }
    }

    void finishChanges() {
        if (this.processor != null) {
            this.processor.finish();
        }
    }

    boolean applyBlock(Object section, InjectedStorage holder, int index, ImmutableBlockState previous, @Nullable LinCompoundTag tile, @Nullable AbstractChangeSet history) {
        int x = index & 15;
        int y = index >> 8;
        int z = (index >> 4) & 15;
        Object nativeState = LevelChunkSectionProxy.INSTANCE.getBlockState(section, x, y, z);
        ImmutableBlockState next = nativeState instanceof DelegatingBlockState custom ? custom.blockState() : null;
        boolean unchanged = next == null ? previous.isEmpty() : next == previous;
        boolean hasEntity = next != null && next.hasBlockEntity();
        boolean restore = tile != null && hasEntity && WorldEditBlockEntityData.matches(tile, next);
        if (unchanged && !restore) {
            return false;
        }

        boolean recordRemoval = history != null && previous.hasBlockEntity();
        boolean recordCreation = history != null && hasEntity;
        if (!restore && !recordRemoval && !recordCreation) {
            WorldStorageInjector.updateEditedBlockState(x, y, z, nativeState, previous, holder, null);
            return true;
        }

        SectionPos origin = holder.pos();
        BlockPos pos = new BlockPos(origin.minBlockX() + x, origin.minBlockY() + y, origin.minBlockZ() + z);
        BlockEntity replacement = restore ? this.restoreEntity(tile, next, pos) : null;
        if (unchanged && replacement == null) {
            return false;
        }
        CEChunk chunk = holder.chunk();
        if (recordRemoval) {
            recordEntity(history, chunk, pos, false);
        }
        WorldStorageInjector.updateEditedBlockState(x, y, z, nativeState, previous, holder, replacement);
        if (recordCreation) {
            recordEntity(history, chunk, pos, true);
        }
        return true;
    }

    @Nullable
    private BlockEntity restoreEntity(LinCompoundTag tile, ImmutableBlockState state, BlockPos pos) {
        // 先完整加载快照。损坏时保留同类型容器的内容，新容器按默认状态创建。
        try {
            return WorldEditBlockEntityData.restore(tile, state, pos);
        } catch (IOException | RuntimeException e) {
            String message = "Cannot restore " + state.owner().value().id() + " in " + this.world.name() + " at " + pos;
            this.recordFailure(new IllegalStateException(message, e));
            return null;
        }
    }

    void saveChunk(CEChunk chunk) {
        chunk.setUnsaved(false);
        try {
            WorldDataStorage storage = chunk.world.worldDataStorage();
            if (this.processor == null) {
                storage.writeChunkAt(chunk.chunkPos(), chunk);
            } else {
                storage.writeChunkSnapshot(chunk);
            }
        } catch (IOException e) {
            chunk.setUnsaved(true);
            this.recordFailure(new UncheckedIOException("Cannot save FAWE changes in " + this.world.name() + " at " + chunk.chunkPos(), e));
        } catch (RuntimeException e) {
            chunk.setUnsaved(true);
            this.recordFailure(e);
        }
    }

    private static final class Integration implements Listener {
        private final Field tile;
        private final BlockState[] customStates;
        private final FaweCompoundTag emptyTile = FaweCompoundTag.of(LinCompoundTag.builder().build());

        private Integration(Field tile, BlockState[] customStates) {
            this.tile = tile;
            this.customStates = customStates;
            List<String> allowed = Settings.settings().EXTENT.ALLOWED_PLUGINS;
            for (String name : List.of(FastAsyncWorldEditDelegate.class.getName(), FaweDirectExtent.class.getName(), FaweBatchExtent.class.getName())) {
                if (!allowed.contains(name)) {
                    allowed.add(name);
                }
            }
        }

        @EventHandler
        public void onReload(CraftEngineReloadEvent event) throws IllegalAccessException {
            // 每次重载发布一份新映射，原版方块映射为空状态，不能批量替换的自定义方块映射为 null。
            ImmutableBlockState[] states = BlockTypesCache.states.length <= MAX_FAWE_STATES ? new ImmutableBlockState[stateIds.length] : null;
            if (states != null) {
                Arrays.fill(states, EmptyBlockDefinition.STATE);
            }
            for (BlockState state : this.customStates) {
                int ordinal = state.getOrdinal();
                ImmutableBlockState custom = customState(ordinal);
                if (states != null) {
                    states[ordinal] = FaweSectionPalette.isPlain(custom) ? custom : null;
                }
                // Clipboards read NBT only for containers. Keep the native material instance used by FAWE's chunk writers.
                Object material = state.getMaterial();
                Object current = this.tile.get(material);
                if (custom != null && custom.hasBlockEntity()) {
                    if (current == null) {
                        this.tile.set(material, this.emptyTile);
                    }
                } else if (current == this.emptyTile) {
                    this.tile.set(material, null);
                }
            }
            sectionStates = states;
        }

        @Subscribe
        @SuppressWarnings("unused")
        public void onEditSessionEvent(EditSessionEvent event) {
            BukkitWorldManager manager = BukkitWorldManager.instance();
            if (event.getWorld() == null || !manager.initialized()) {
                return;
            }
            Extent child = event.getExtent();
            if (event.getStage() == EditSession.Stage.BEFORE_HISTORY) {
                // 批量调用会被直接转发到最内层。仅在需要逐块经过区域和历史检查时接管。
                ExtentTraverser<Extent> chain = new ExtentTraverser<>(child);
                ExtentTraverser<FastAsyncWorldEditDelegate> delegate = chain.find(FastAsyncWorldEditDelegate.class);
                if (delegate != null && (delegate.get() instanceof FaweDirectExtent || chain.find(HistoryExtent.class) != null)) {
                    event.setExtent(new FaweBatchExtent(child));
                }
                return;
            }
            if (event.getStage() != EditSession.Stage.BEFORE_CHANGE) {
                return;
            }
            org.bukkit.World platformWorld = Bukkit.getWorld(event.getWorld().getName());
            if (platformWorld == null) {
                return;
            }
            CEWorld storage = manager.getStorageWorld(platformWorld);
            if (storage == null) {
                return;
            }
            BukkitWorld world = (BukkitWorld) storage.world();
            // FAWE 2.13.0 的 findAndGet 使用对象身份查找 Class，必须直接调用 find(Class)。
            ExtentTraverser<?> queueNode = new ExtentTraverser<>(child).find(IQueueExtent.class);
            IQueueExtent<?> queue = queueNode == null ? null : (IQueueExtent<?>) queueNode.get();
            event.setExtent(queue == null ? new FaweDirectExtent(child, world) : new FastAsyncWorldEditDelegate(child, world, queue));
        }
    }
}
