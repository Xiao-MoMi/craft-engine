package net.momirealms.craftengine.core.pack.allocator;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.momirealms.craftengine.core.block.AutoStateGroup;
import net.momirealms.craftengine.core.block.AutoStateGroups;
import net.momirealms.craftengine.core.block.BlockStateWrapper;
import net.momirealms.craftengine.core.util.CompletableFutures;
import net.momirealms.craftengine.core.util.FileUtils;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;

public final class VisualBlockStateAllocator {
    private final Path cacheFilePath;
    private final Map<String, BlockStateWrapper> cachedBlockStates = new LinkedHashMap<>();
    private final Map<String, Request> pendingAllocations = new HashMap<>();
    private final Map<String, GroupState> groupsById = new HashMap<>();
    private final Map<Key, List<GroupState>> groupsByBlock = new HashMap<>();
    private List<AutoStateGroup> activeGroups = List.of();
    private final BlockStateCandidate[] candidates;
    private final Function<String, BlockStateWrapper> factory;
    private final List<CompletableFuture<?>> combinedFutures = new ArrayList<>();
    private final Set<BlockStateWrapper> forcedStates = new HashSet<>();
    private boolean dirty;
    private long lastModified;

    public VisualBlockStateAllocator(Path cacheFilePath, int vanillaBlockStateCount, Function<String, BlockStateWrapper> factory) {
        this.cacheFilePath = cacheFilePath;
        this.candidates = new BlockStateCandidate[vanillaBlockStateCount];
        this.factory = factory;
    }

    public void clear() {
        this.activeGroups = List.of();
        this.pendingAllocations.clear();
        this.forcedStates.clear();
        this.combinedFutures.clear();
        this.groupsById.clear();
        this.groupsByBlock.clear();
        Arrays.fill(this.candidates, null);
    }

    public void reset() {
        if (!this.activeGroups.isEmpty()) {
            this.clear();
        }
        this.activeGroups = AutoStateGroups.values();
        for (AutoStateGroup group : this.activeGroups) {
            GroupState state = new GroupState(group);
            for (String id : group.ids()) {
                this.groupsById.put(id, state);
                if (id.indexOf(':') < 0) {
                    this.groupsById.put(Key.CRAFTENGINE_NAMESPACE + ":" + id, state);
                }
            }
            for (Key block : group.blocks()) {
                this.groupsByBlock.computeIfAbsent(block, k -> new ArrayList<>()).add(state);
            }
        }
    }

    public List<AutoStateGroup> groups() {
        return this.activeGroups;
    }

    @Nullable
    public AutoStateGroup groupById(String id) {
        GroupState state = this.groupsById.get(id);
        return state != null ? state.definition : null;
    }

    public List<BlockStateCandidate> candidates(AutoStateGroup group) {
        GroupState state = this.groupsById.get(group.id());
        return state == null ? List.of() : state.view;
    }

    public void addCandidate(Key block, BlockStateWrapper state, BiConsumer<BlockStateWrapper, RuntimeException> onError) {
        List<GroupState> matching = this.groupsByBlock.get(block);
        int id = state.registryId();
        if (matching == null || this.candidates[id] != null) {
            return;
        }
        // 重叠的组共用同一候选，确保一个原版状态只被分配一次。
        BlockStateCandidate candidate = null;
        for (GroupState group : matching) {
            try {
                if (!group.definition.predicate().test(state)) {
                    continue;
                }
            } catch (RuntimeException e) {
                onError.accept(state, new IllegalArgumentException("Failed to test auto-state group '" + group.definition.id() + "'", e));
                continue;
            }
            if (candidate == null) {
                candidate = new BlockStateCandidate(state);
                this.candidates[id] = candidate;
            }
            group.candidates.add(candidate);
            group.members.set(id);
        }
    }

    public CompletableFuture<Void> combinedFuture() {
        return CompletableFutures.allOf(this.combinedFutures);
    }

    public List<CompletableFuture<?>> combinedFutures() {
        return this.combinedFutures;
    }

    public synchronized void addCombinedFuture(@Nullable CompletableFuture<Void> future) {
        this.combinedFutures.add(future);
    }

    public boolean isForcedState(final BlockStateWrapper state) {
        return this.forcedStates.contains(state);
    }

    @NotNull
    public Map<String, BlockStateWrapper> cachedBlockStates() {
        return Collections.unmodifiableMap(this.cachedBlockStates);
    }

    public synchronized CompletableFuture<BlockStateWrapper> assignFixedBlockState(String name, BlockStateWrapper state) {
        this.cachedBlockStates.remove(name);
        this.forcedStates.add(state);
        BlockStateCandidate candidate = this.candidates[state.registryId()];
        if (candidate != null) {
            candidate.setUsed();
        }
        return CompletableFuture.completedFuture(state);
    }

    public synchronized CompletableFuture<BlockStateWrapper> requestAutoState(String name, AutoStateGroup group) {
        Request existing = this.pendingAllocations.get(name);
        if (existing != null) {
            return existing.future;
        }
        GroupState state = this.groupsById.get(group.id());
        if (state == null) {
            throw new IllegalArgumentException("Unknown auto-state group '" + group.key() + "'");
        }
        Request request = new Request(name, state, new CompletableFuture<>());
        this.pendingAllocations.put(name, request);
        state.pending.add(request);
        return request.future;
    }

    public List<String> cleanupUnusedIds(Predicate<BlockStateWrapper> shouldRemove) {
        List<String> idsToRemove = new ArrayList<>();
        for (Map.Entry<String, BlockStateWrapper> entry : this.cachedBlockStates.entrySet()) {
            if (shouldRemove.test(entry.getValue())) {
                idsToRemove.add(entry.getKey());
            }
        }
        if (!idsToRemove.isEmpty()) {
            this.dirty = true;
            for (String id : idsToRemove) {
                this.cachedBlockStates.remove(id);
            }
        }
        return idsToRemove;
    }

    public void processPendingAllocations() {
        // 先恢复有效的缓存，并为本轮没有加载的外观保留原来的状态。
        for (Map.Entry<String, BlockStateWrapper> entry : this.cachedBlockStates.entrySet()) {
            BlockStateCandidate candidate = this.candidates[entry.getValue().registryId()];
            if (candidate == null || candidate.isUsed()) {
                continue;
            }
            Request request = this.pendingAllocations.get(entry.getKey());
            if (request == null) {
                candidate.setUsed();
            } else if (request.group.members.get(candidate.blockState().registryId())) {
                candidate.setUsed();
                request.future.complete(candidate.blockState());
            }
        }
        this.pendingAllocations.clear();

        // 不同组的候选可能重叠，按注册顺序分配，避免异步请求的到达顺序改变组优先级。
        for (AutoStateGroup group : this.activeGroups) {
            GroupState state = this.groupsById.get(group.id());
            for (Request request : state.pending) {
                if (request.future.isDone()) {
                    continue;
                }
                BlockStateCandidate candidate = state.nextCandidate();
                if (candidate == null) {
                    request.future.completeExceptionally(new StateExhaustedException(group, request.name));
                    continue;
                }
                candidate.setUsed();
                this.cachedBlockStates.put(request.name, candidate.blockState());
                this.dirty = true;
                request.future.complete(candidate.blockState());
            }
            state.pending.clear();
        }
    }

    private record Request(String name, GroupState group, CompletableFuture<BlockStateWrapper> future) {
    }

    private static final class GroupState {
        private final AutoStateGroup definition;
        private final BitSet members = new BitSet();
        private final List<BlockStateCandidate> candidates = new ArrayList<>();
        private final List<BlockStateCandidate> view = Collections.unmodifiableList(this.candidates);
        private final List<Request> pending = new ArrayList<>();
        private int cursor;

        private GroupState(AutoStateGroup definition) {
            this.definition = definition;
        }

        @Nullable
        private BlockStateCandidate nextCandidate() {
            while (this.cursor < this.candidates.size()) {
                BlockStateCandidate candidate = this.candidates.get(this.cursor++);
                if (!candidate.isUsed()) {
                    return candidate;
                }
            }
            return null;
        }
    }

    public static class StateExhaustedException extends RuntimeException {
        private final AutoStateGroup group;
        private final String appearance;

        public StateExhaustedException(AutoStateGroup group, String appearance) {
            this.group = group;
            this.appearance = appearance;
        }

        public String appearance() {
            return this.appearance;
        }

        public AutoStateGroup group() {
            return this.group;
        }

        @Override
        public String getMessage() {
            return toString();
        }

        @Override
        public String toString() {
            return "StateExhaustedException{" +
                    "group=" + this.group.id() +
                    ", appearance='" + this.appearance + '\'' +
                    '}';
        }
    }

    /**
     * 从文件加载缓存
     */
    public void loadFromCache() throws IOException {
        if (!Files.exists(this.cacheFilePath)) {
            if (!this.cachedBlockStates.isEmpty()) {
                this.cachedBlockStates.clear();
            }
            return;
        }

        long lastTime = Files.getLastModifiedTime(this.cacheFilePath).toMillis();
        if (lastTime != this.lastModified) {
            this.lastModified = lastTime;
            this.cachedBlockStates.clear();
            JsonElement element = GsonHelper.readJsonFromFile(this.cacheFilePath);
            if (element instanceof JsonObject jsonObject) {
                for (Map.Entry<String, JsonElement> entry : jsonObject.entrySet()) {
                    if (entry.getValue() instanceof JsonPrimitive primitive) {
                        String id = primitive.getAsString();
                        BlockStateWrapper state = this.factory.apply(id);
                        if (state != null) {
                            this.cachedBlockStates.put(entry.getKey(), state);
                        }
                    }
                }
            }
        }
    }

    /**
     * 保存缓存到文件
     */
    public void saveToCache() throws IOException {
        if (!this.dirty) {
            return;
        }

        this.dirty = false;

        // 创建按ID排序的TreeMap
        Map<BlockStateWrapper, String> sortedById = new TreeMap<>();
        for (Map.Entry<String, BlockStateWrapper> entry : this.cachedBlockStates.entrySet()) {
            sortedById.put(entry.getValue(), entry.getKey());
        }
        // 创建有序的JSON对象
        JsonObject sortedJsonObject = new JsonObject();
        for (Map.Entry<BlockStateWrapper, String> entry : sortedById.entrySet()) {
            sortedJsonObject.addProperty(entry.getValue(), entry.getKey().getAsString());
        }
        if (sortedJsonObject.asMap().isEmpty()) {
            if (Files.exists(this.cacheFilePath)) {
                Files.delete(this.cacheFilePath);
            }
        } else {
            FileUtils.createDirectoriesSafe(this.cacheFilePath.getParent());
            GsonHelper.writeJsonFile(sortedJsonObject, this.cacheFilePath);
        }
    }
}
