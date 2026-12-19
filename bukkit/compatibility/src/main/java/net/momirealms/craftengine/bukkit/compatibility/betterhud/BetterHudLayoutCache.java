package net.momirealms.craftengine.bukkit.compatibility.betterhud;

final class BetterHudLayoutCache {
    private final BetterHudLayoutState[] states;
    final BetterHudLayerCache[] shared;
    private final int timed;

    BetterHudLayoutCache(BetterHudLayout layout) {
        int size = layout.layers().size();
        int frames = layout.offsets().size();
        int timed = size;
        BetterHudLayerCache[] shared = null;
        // 布局限制刷新时，每帧都要保留上次的图层内容。仅布局和图层均逐 tick 求值时才可跨帧复用。
        if (frames > 1 && layout.interval() == 1) {
            for (int i = 0; i < size; i++) {
                if (layout.layers().get(i).position().interval() != 1) {
                    continue;
                }
                if (shared == null) {
                    shared = new BetterHudLayerCache[size];
                }
                shared[i] = new BetterHudLayerCache();
                timed--;
            }
        }
        this.shared = shared;
        this.timed = timed;
        this.states = new BetterHudLayoutState[timed == 0 ? 1 : frames];
    }

    BetterHudLayoutState state(int index) {
        int slot = this.states.length == 1 ? 0 : index;
        BetterHudLayoutState state = this.states[slot];
        if (state == null) {
            state = new BetterHudLayoutState(this.timed);
            this.states[slot] = state;
        }
        return state;
    }
}
