package net.momirealms.craftengine.core.world.chunk.storage;

public enum StorageType {
    MCA,
    LINEAR,
    PDC,
    NONE;

    public boolean requiresWorldChunk() {
        return this == PDC;
    }
}
