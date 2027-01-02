package net.momirealms.craftengine.core.pack;

public enum PackSourceType {
    DIRECTORY,
    ZIP,
    EXTERNAL_DIRECTORY,
    EXTERNAL_ZIP;

    static PackSourceType of(boolean external, boolean archive) {
        if (external) {
            return archive ? EXTERNAL_ZIP : EXTERNAL_DIRECTORY;
        }
        return archive ? ZIP : DIRECTORY;
    }

    public boolean external() {
        return this == EXTERNAL_DIRECTORY || this == EXTERNAL_ZIP;
    }

    public boolean archive() {
        return this == ZIP || this == EXTERNAL_ZIP;
    }
}
