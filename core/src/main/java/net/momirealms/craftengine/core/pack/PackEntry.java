package net.momirealms.craftengine.core.pack;

import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;

public final class PackEntry {
    private final PackSource source;
    private final PackStatus status;
    private final Pack pack;
    private final PackDiagnostic reason;

    PackEntry(PackSource source, PackStatus status, @Nullable Pack pack, @Nullable PackDiagnostic reason) {
        this.source = source;
        this.status = status;
        this.pack = pack;
        this.reason = reason;
    }

    public String id() {
        return this.pack == null ? this.reason.id() : this.pack.id();
    }

    public Path path() {
        return this.source.path();
    }

    public PackStatus status() {
        return this.status;
    }

    public PackSourceType sourceType() {
        return this.source.type();
    }

    @Nullable
    public String owner() {
        return this.source.owner();
    }

    @Nullable
    public Pack pack() {
        return this.pack;
    }

    @Nullable
    public PackDiagnostic reason() {
        return this.reason;
    }

    public boolean editable() {
        return this.pack != null && !this.source.type().external();
    }
}
