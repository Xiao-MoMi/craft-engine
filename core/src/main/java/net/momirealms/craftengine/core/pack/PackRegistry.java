package net.momirealms.craftengine.core.pack;

import org.jetbrains.annotations.Nullable;

import java.util.*;

public final class PackRegistry {
    static final PackRegistry EMPTY = new PackRegistry(Map.of(), List.of(), List.of());
    private final Map<String, Pack> packs;
    private final Map<String, PackEntry> selected;
    private final Map<String, List<String>> dependents;
    private final List<PackEntry> entries;
    private final List<PackDiagnostic> diagnostics;

    PackRegistry(Map<String, Pack> packs, List<PackEntry> skipped, List<PackDiagnostic> diagnostics) {
        this.packs = Collections.unmodifiableMap(packs);
        this.selected = new HashMap<>();
        this.dependents = new HashMap<>();
        this.diagnostics = List.copyOf(diagnostics);
        List<PackEntry> entries = new ArrayList<>(packs.size() + skipped.size());
        for (Pack pack : packs.values()) {
            PackEntry entry = new PackEntry(pack.source(), pack.status(), pack, pack.blockingIssue());
            this.selected.put(pack.id(), entry);
            entries.add(entry);
            for (String dependency : pack.dependencies()) {
                this.dependents.computeIfAbsent(dependency, key -> new ArrayList<>()).add(pack.id());
            }
        }
        this.dependents.replaceAll((key, value) -> List.copyOf(value));
        entries.addAll(skipped);
        this.entries = List.copyOf(entries);
    }

    public Collection<Pack> packs() {
        return this.packs.values();
    }

    public List<PackEntry> entries() {
        return this.entries;
    }

    public List<PackDiagnostic> diagnostics() {
        return this.diagnostics;
    }

    @Nullable
    public PackEntry entry(String id) {
        return this.selected.get(id);
    }

    @Nullable
    public Pack pack(String id) {
        return this.packs.get(id);
    }

    public boolean isPackEnabled(String id) {
        Pack pack = this.pack(id);
        return pack != null && pack.enabled();
    }

    public List<String> dependencies(String id) {
        Pack pack = this.pack(id);
        return pack == null ? List.of() : pack.dependencies();
    }

    public List<String> dependents(String id) {
        return this.dependents.getOrDefault(id, List.of());
    }

    public List<String> affectedBy(String id) {
        if (!this.isPackEnabled(id) || !this.dependents.containsKey(id)) {
            return List.of();
        }
        Set<String> affected = new LinkedHashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        queue.add(id);
        while (!queue.isEmpty()) {
            for (String child : this.dependents(queue.removeFirst())) {
                if (this.isPackEnabled(child) && affected.add(child)) {
                    queue.addLast(child);
                }
            }
        }
        return List.copyOf(affected);
    }
}
