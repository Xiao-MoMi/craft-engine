package net.momirealms.craftengine.core.pack;

import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class Pack extends PackRoot {
    private final PackSource source;
    private final PackMeta meta;
    private final String id;
    private final boolean configuredEnabled;
    private final PackDiagnostic blockingIssue;
    private final List<PackRoot> subpacks;
    private final List<String> disabledSubpacks;

    public Pack(Path folder, PackMeta meta, boolean enabled) {
        this(new PackSource(folder), folder, meta, enabled, List.of());
    }

    public Pack(Path folder, PackMeta meta, boolean enabled, List<String> subpacks) {
        this(new PackSource(folder), folder, meta, enabled, subpacks);
    }

    Pack(PackSource source, Path folder, PackMeta meta, boolean enabled, List<String> subpacks) {
        this(source, folder, new PackManifest(meta, enabled, subpacks, List.of()));
    }

    Pack(PackSource source, Path folder, PackManifest manifest) {
        super(folder);
        this.source = source;
        this.meta = manifest.meta();
        this.id = this.meta.id() == null ? source.defaultId() : this.meta.id();
        this.configuredEnabled = manifest.enabled();
        this.disabledSubpacks = manifest.disabledSubpacks();
        List<String> subpacks = manifest.subpacks();
        this.blockingIssue = null;
        if (subpacks.isEmpty()) {
            this.subpacks = List.of();
        } else {
            Path parent = folder.resolve("subpacks");
            List<PackRoot> roots = new ArrayList<>(subpacks.size());
            for (String subpack : subpacks) {
                roots.add(new PackRoot(parent.resolve(subpack)));
            }
            this.subpacks = roots;
        }
    }

    private Pack(Pack pack, PackDiagnostic reason) {
        super(pack);
        this.source = pack.source;
        this.meta = pack.meta;
        this.id = pack.id;
        this.configuredEnabled = pack.configuredEnabled;
        this.blockingIssue = reason;
        this.subpacks = pack.subpacks;
        this.disabledSubpacks = pack.disabledSubpacks;
    }

    public PackSource source() {
        return this.source;
    }

    Pack blocked(PackDiagnostic reason) {
        return new Pack(this, reason);
    }

    public String name() {
        return this.source.name();
    }

    public String id() {
        return this.id;
    }

    public List<String> dependencies() {
        return this.meta.dependencies();
    }

    public String namespace() {
        return this.meta.namespace();
    }

    public boolean configuredEnabled() {
        return this.configuredEnabled;
    }

    public boolean enabled() {
        return this.configuredEnabled && this.blockingIssue == null;
    }

    @Nullable
    public String blockedReason() {
        return this.blockingIssue == null ? null : this.blockingIssue.message();
    }

    @Nullable
    public PackDiagnostic blockingIssue() {
        return this.blockingIssue;
    }

    public PackStatus status() {
        if (!this.configuredEnabled) {
            return PackStatus.DISABLED;
        }
        return this.blockingIssue == null ? PackStatus.ENABLED : PackStatus.BLOCKED;
    }

    public PackMeta meta() {
        return this.meta;
    }

    public List<String> disabledSubpacks() {
        return this.disabledSubpacks;
    }

    public int rootCount() {
        return 1 + this.subpacks.size();
    }

    /** Index zero is the pack itself, followed by enabled subpacks in configuration order. */
    public PackRoot root(int index) {
        return index == 0 ? this : this.subpacks.get(index - 1);
    }
}
