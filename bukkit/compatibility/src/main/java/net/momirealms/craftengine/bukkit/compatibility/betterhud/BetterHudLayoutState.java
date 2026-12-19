package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import org.jetbrains.annotations.Nullable;

final class BetterHudLayoutState {
    final BetterHudLayerCache[] entries;
    long last = -1;
    boolean visible;

    BetterHudLayoutState(int size) {
        this.entries = new BetterHudLayerCache[size];
        for (int i = 0; i < size; i++) {
            this.entries[i] = new BetterHudLayerCache();
        }
    }

    void hide(@Nullable BetterHudLayerCache[] shared) {
        for (BetterHudLayerCache entry : this.entries) {
            entry.reset();
        }
        if (shared != null) {
            for (BetterHudLayerCache entry : shared) {
                if (entry != null) {
                    entry.reset();
                }
            }
        }
    }
}
