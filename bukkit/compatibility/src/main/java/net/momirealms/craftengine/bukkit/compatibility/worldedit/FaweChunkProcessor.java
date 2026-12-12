package net.momirealms.craftengine.bukkit.compatibility.worldedit;

import com.fastasyncworldedit.core.extent.processor.ProcessorScope;
import com.fastasyncworldedit.core.history.changeset.AbstractChangeSet;
import com.fastasyncworldedit.core.nbt.FaweCompoundTag;
import com.fastasyncworldedit.core.queue.IBatchProcessor;
import com.fastasyncworldedit.core.queue.IChunk;
import com.fastasyncworldedit.core.queue.IChunkGet;
import com.fastasyncworldedit.core.queue.IChunkSet;
import com.fastasyncworldedit.core.queue.IQueueExtent;
import com.sk89q.worldedit.extent.Extent;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.block.BlockTypesCache;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.momirealms.craftengine.core.block.EmptyBlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.world.chunk.CEChunk;
import net.momirealms.craftengine.core.world.chunk.CESection;
import net.momirealms.craftengine.core.world.chunk.InjectedStorage;
import net.momirealms.craftengine.proxy.minecraft.world.level.chunk.ChunkAccessProxy;
import org.bukkit.Bukkit;
import org.enginehub.linbus.tree.LinCompoundTag;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.BitSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

final class FaweChunkProcessor implements IBatchProcessor {
    private static final BitSet EMPTY_SECTION = new BitSet(0);
    private static final BitSet FULL_SECTION = new BitSet(FaweSectionPalette.SIZE);

    static {
        FULL_SECTION.set(0, FaweSectionPalette.SIZE);
    }

    private final FastAsyncWorldEditDelegate delegate;
    @Nullable
    private final IQueueExtent<?> legacyQueue;
    private final Map<IChunkSet, ChunkTask> submitted = new IdentityHashMap<>();
    private final Set<ChunkTask> pending = new LinkedHashSet<>();
    @Nullable
    volatile AbstractChangeSet history;

    FaweChunkProcessor(FastAsyncWorldEditDelegate delegate, @Nullable IQueueExtent<?> legacyQueue) {
        this.delegate = delegate;
        this.legacyQueue = legacyQueue;
    }

    @Override
    public ProcessorScope getScope() {
        return ProcessorScope.READING_BLOCKS;
    }

    @Override
    public Extent construct(Extent child) {
        return child;
    }

    @Override
    public IChunkSet processSet(IChunk chunk, IChunkGet get, IChunkSet set) {
        int x = chunk.getX();
        int z = chunk.getZ();
        int min = set.getMinSectionPosition();
        int max = set.getMaxSectionPosition();
        Snapshots snapshots = extractSnapshots(set, min, max);
        CEChunk loaded = this.delegate.world.storageWorld().getChunkAtIfLoaded(x, z);
        ImmutableBlockState[] states = loaded == null ? null : FastAsyncWorldEditDelegate.sectionStates();
        SectionEdits[] edits = collectEdits(set, min, max, snapshots, states);
        if (edits == null) {
            return set;
        }
        this.awaitWriteCapacity();
        if (loaded == null) {
            // 预加载未绑定的区块，避免同步 flush 返回后 FAWE 才写入原生区段。
            get.load(min);
        }
        ChunkTask task = new ChunkTask(x, z, min, edits, snapshots, loaded, states);
        synchronized (this) {
            this.submitted.put(set, task);
            this.pending.add(task);
        }
        return set;
    }

    static int chunkIndex(int x, int y, int z) {
        return (y << 8) | ((z & 15) << 4) | (x & 15);
    }

    private static final class Snapshots {
        private final BitSet layers = new BitSet();
        private final Int2ObjectMap<LinCompoundTag> tiles = new Int2ObjectOpenHashMap<>();
    }

    @Nullable
    private static Snapshots extractSnapshots(IChunkSet set, int min, int max) {
        Map<BlockVector3, FaweCompoundTag> tiles = set.tiles();
        if (tiles.isEmpty()) {
            return null;
        }
        // 仅取走 CE 的快照，保留原版方块实体供 FAWE 写入。
        Snapshots snapshots = null;
        Iterator<Map.Entry<BlockVector3, FaweCompoundTag>> iterator = tiles.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<BlockVector3, FaweCompoundTag> entry = iterator.next();
            LinCompoundTag tile = entry.getValue().linTag();
            if (!WorldEditBlockEntityData.isSnapshot(tile)) {
                continue;
            }
            BlockVector3 pos = entry.getKey();
            int index = chunkIndex(pos.x(), pos.y(), pos.z());
            iterator.remove();
            int layer = index >> 12;
            if (layer < min || layer > max) {
                continue;
            }
            if (snapshots == null) {
                snapshots = new Snapshots();
            }
            snapshots.layers.set(layer - min);
            snapshots.tiles.put(index, tile);
        }
        return snapshots;
    }

    @Nullable
    private static SectionEdits[] collectEdits(IChunkSet set, int min, int max, @Nullable Snapshots snapshots, @Nullable ImmutableBlockState[] states) {
        SectionEdits[] edits = null;
        for (int layer = min; layer <= max; layer++) {
            char[] blocks = set.loadIfPresent(layer);
            if (blocks == null) {
                continue;
            }
            if (edits == null) {
                edits = new SectionEdits[max - min + 1];
            }
            // 即使整段只写入原版方块，也要重新绑定可能被 FAWE 替换的区段。
            boolean hasSnapshots = snapshots != null && snapshots.layers.get(layer - min);
            edits[layer - min] = SectionEdits.capture(layer, blocks, hasSnapshots ? null : states);
        }
        return edits;
    }

    private record SectionEdits(BitSet written, BitSet custom, @Nullable CESection prepared) {
        private static final SectionEdits VANILLA = new SectionEdits(FULL_SECTION, EMPTY_SECTION, null);

        private static SectionEdits capture(int layer, char[] blocks, @Nullable ImmutableBlockState[] states) {
            if (states != null && isUniform(blocks)) {
                int ordinal = blocks[0];
                ImmutableBlockState state = states[ordinal];
                if (state == EmptyBlockDefinition.STATE) {
                    return VANILLA;
                }
                return new SectionEdits(FULL_SECTION, FULL_SECTION, state == null ? null : FaweSectionPalette.uniform(layer, state));
            }
            if (isAllCustom(blocks)) {
                CESection prepared = states == null ? null : FaweSectionPalette.prepare(layer, blocks, states);
                return new SectionEdits(FULL_SECTION, FULL_SECTION, prepared);
            }
            return captureMixed(layer, blocks, states);
        }

        private static boolean isAllCustom(char[] blocks) {
            for (char ordinal : blocks) {
                if (!FastAsyncWorldEditDelegate.isCustomOrdinal(ordinal)) {
                    return false;
                }
            }
            return true;
        }

        private static SectionEdits captureMixed(int layer, char[] blocks, @Nullable ImmutableBlockState[] states) {
            // 掩码、范围限制和相同状态过滤都可能留下未写入位置，不能只根据选区判断整段覆盖。
            BitSet written = FULL_SECTION;
            BitSet custom = EMPTY_SECTION;
            for (int i = 0; i < blocks.length; i++) {
                int ordinal = blocks[i];
                if (ordinal == BlockTypesCache.ReservedIDs.__RESERVED__) {
                    if (written == FULL_SECTION) {
                        written = new BitSet(blocks.length);
                        written.set(0, i);
                    }
                    while (i + 1 < blocks.length && blocks[i + 1] == BlockTypesCache.ReservedIDs.__RESERVED__) {
                        i++;
                    }
                    continue;
                }
                if (written != FULL_SECTION) {
                    written.set(i);
                }
                if (FastAsyncWorldEditDelegate.isCustomOrdinal(ordinal)) {
                    if (custom == EMPTY_SECTION) {
                        custom = new BitSet(blocks.length);
                    }
                    custom.set(i);
                }
            }
            if (written != FULL_SECTION || states == null) {
                return new SectionEdits(written, custom, null);
            }
            if (custom == EMPTY_SECTION) {
                return VANILLA;
            }
            return new SectionEdits(FULL_SECTION, custom, FaweSectionPalette.prepare(layer, blocks, states));
        }

        private static boolean isUniform(char[] blocks) {
            if (blocks[0] == BlockTypesCache.ReservedIDs.__RESERVED__) {
                return false;
            }
            for (int i = 1; i < blocks.length; i++) {
                if (blocks[i] != blocks[0]) {
                    return false;
                }
            }
            return true;
        }
    }

    @Override
    public void postProcess(IChunk chunk, IChunkGet before, IChunkSet applied) {
        ChunkTask task;
        synchronized (this) {
            task = this.submitted.remove(applied);
        }
        if (task != null) {
            task.schedule();
        }
    }

    void finish() {
        if (this.legacyQueue != null) {
            // Before FAWE 2.15, flush() left lastChunk pointing to an already submitted chunk.
            this.legacyQueue.trim(false);
        }
        ChunkTask[] tasks;
        synchronized (this) {
            if (this.pending.isEmpty()) {
                return;
            }
            tasks = this.pending.toArray(ChunkTask[]::new);
            this.submitted.clear();
        }
        // The native write is complete at flush, but FAWE can dispatch its finalizer afterwards.
        // Drain on the owning thread when it is the caller so a synchronous commit cannot wait on itself.
        for (ChunkTask task : tasks) {
            if (this.delegate.ownsChunk(task.x, task.z)) {
                task.run();
            } else {
                task.schedule();
            }
        }
        for (ChunkTask task : tasks) {
            task.done.join();
        }
        this.awaitWriteCapacity();
    }

    private void awaitWriteCapacity() {
        // 大批量编辑在 FAWE 工作线程限流，区块所属线程只提交快照。
        if (!Bukkit.isPrimaryThread()) {
            this.delegate.world.storageWorld().worldDataStorage().awaitWriteCapacity();
        }
    }

    private final class ChunkTask implements Runnable {
        private final int x;
        private final int z;
        private final int min;
        private final SectionEdits[] edits;
        @Nullable
        private final Snapshots snapshots;
        @Nullable
        private final CEChunk original;
        @Nullable
        private final ImmutableBlockState[] states;
        @Nullable
        private final AbstractChangeSet history;
        private final CompletableFuture<Void> done = new CompletableFuture<>();
        private boolean scheduled;

        private ChunkTask(int x, int z, int min, SectionEdits[] edits, @Nullable Snapshots snapshots, @Nullable CEChunk original, @Nullable ImmutableBlockState[] states) {
            this.x = x;
            this.z = z;
            this.min = min;
            this.edits = edits;
            this.snapshots = snapshots;
            this.original = original;
            this.states = states;
            this.history = FaweChunkProcessor.this.history;
        }

        @Override
        public void run() {
            if (this.done.isDone()) {
                return;
            }
            try {
                this.reconcile();
            } catch (RuntimeException e) {
                FaweChunkProcessor.this.delegate.recordFailure(e);
            } finally {
                this.complete();
            }
        }

        private void reconcile() {
            FastAsyncWorldEditDelegate delegate = FaweChunkProcessor.this.delegate;
            CEChunk chunk = delegate.loadedChunk(this.x, this.z);
            Object[] sections = ChunkAccessProxy.INSTANCE.getSections(chunk.chunkAccess().minecraftChunk());
            // 提交抛错后仍会处理待同步的区块，此时只能按实际写入的原生方块同步。
            boolean changed = !delegate.hasFailed() && this.replaceSections(chunk, sections);
            for (int layer = 0; layer < this.edits.length; layer++) {
                SectionEdits edits = this.edits[layer];
                if (edits != null) {
                    int index = chunk.sectionIndex(this.min + layer);
                    InjectedStorage holder = FastAsyncWorldEditDelegate.bindSection(chunk, sections, index);
                    changed |= this.applySection(sections[index], holder, edits, layer);
                }
            }
            if (changed) {
                delegate.saveChunk(chunk);
            }
        }

        private boolean replaceSections(CEChunk chunk, Object[] sections) {
            if (chunk != this.original || this.states == null || this.states != FastAsyncWorldEditDelegate.sectionStates()) {
                return false;
            }
            CESection[] replacements = null;
            Object[] verified = null;
            int count = 0;
            for (int layer = 0; layer < this.edits.length; layer++) {
                SectionEdits edits = this.edits[layer];
                if (edits == null) {
                    continue;
                }
                CESection prepared = edits.prepared();
                if (prepared == null && edits != SectionEdits.VANILLA) {
                    continue;
                }
                int index = chunk.sectionIndex(this.min + layer);
                CESection previous = chunk.sections()[index];
                if (edits == SectionEdits.VANILLA) {
                    if (previous.isEmpty()) {
                        continue;
                    }
                    prepared = FaweSectionPalette.uniform(previous.sectionY, EmptyBlockDefinition.STATE);
                }
                Object section = sections[index];
                FaweSectionPalette.Result result = FaweSectionPalette.checkReplacement(previous, prepared);
                if (result == FaweSectionPalette.Result.FALLBACK) {
                    continue;
                }
                if (result == FaweSectionPalette.Result.UNCHANGED) {
                    FastAsyncWorldEditDelegate.bindSection(chunk, sections, index);
                    this.edits[layer] = null;
                    continue;
                }
                if (replacements == null) {
                    replacements = new CESection[this.edits.length];
                    verified = new Object[this.edits.length];
                }
                verified[count] = section;
                replacements[count++] = prepared;
            }
            return replacements != null && this.commitSections(chunk, sections, replacements, verified, count);
        }

        private boolean commitSections(CEChunk chunk, Object[] sections, CESection[] replacements, Object[] verified, int count) {
            // 只在提交时锁住区段数组，与 CE 的区块加载、卸载和区段替换使用同一把锁。
            synchronized (sections) {
                if (!chunk.isLoaded() || this.states != FastAsyncWorldEditDelegate.sectionStates() || ChunkAccessProxy.INSTANCE.getSections(chunk.chunkAccess().minecraftChunk()) != sections) {
                    return false;
                }
                for (int i = 0; i < count; i++) {
                    if (sections[chunk.sectionIndex(replacements[i].sectionY)] != verified[i]) {
                        return false;
                    }
                }
                chunk.setSections(count == replacements.length ? replacements : Arrays.copyOf(replacements, count));
                // setSections 会更新已有绑定，FAWE 替换了原生区段时还需要重新注入。
                for (int i = 0; i < count; i++) {
                    int y = replacements[i].sectionY;
                    FastAsyncWorldEditDelegate.bindSection(chunk, sections, chunk.sectionIndex(y));
                    this.edits[y - this.min] = null;
                }
            }
            return true;
        }

        private boolean applySection(Object section, InjectedStorage holder, SectionEdits edits, int layer) {
            CESection storage = holder.section();
            // 非空区段还要清理原生状态已是原版方块但 CE 仍有记录的位置。
            BitSet custom = edits.custom();
            BitSet positions = storage.isEmpty() ? custom : edits.written();
            boolean onlyCustom = positions == custom;
            Int2ObjectMap<LinCompoundTag> tiles = this.snapshots != null && this.snapshots.layers.get(layer) ? this.snapshots.tiles : null;
            int offset = storage.sectionY << 12;
            boolean changed = false;
            for (int i = positions.nextSetBit(0); i >= 0; i = positions.nextSetBit(i + 1)) {
                ImmutableBlockState previous = storage.getBlockState(i);
                if (!onlyCustom && previous.isEmpty() && !custom.get(i)) {
                    continue;
                }
                LinCompoundTag tile = tiles == null ? null : tiles.get(offset | i);
                changed |= FaweChunkProcessor.this.delegate.applyBlock(section, holder, i, previous, tile, this.history);
            }
            return changed;
        }

        private synchronized void schedule() {
            if (this.scheduled || this.done.isDone()) {
                return;
            }
            this.scheduled = true;
            try {
                CraftEngine.instance().scheduler().platform().run(this, FaweChunkProcessor.this.delegate.world, this.x, this.z);
            } catch (RuntimeException e) {
                FaweChunkProcessor.this.delegate.recordFailure(e);
                this.complete();
            }
        }

        private void complete() {
            this.done.complete(null);
            synchronized (FaweChunkProcessor.this) {
                FaweChunkProcessor.this.pending.remove(this);
            }
        }
    }
}
