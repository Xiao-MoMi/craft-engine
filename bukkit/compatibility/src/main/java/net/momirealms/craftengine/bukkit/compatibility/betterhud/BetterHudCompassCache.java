package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import kr.toxicity.hud.api.adapter.LocationWrapper;
import kr.toxicity.hud.api.player.PointedLocation;
import net.momirealms.craftengine.bedrock.text.BetterHudFrame;
import net.momirealms.craftengine.bukkit.compatibility.betterhud.BetterHudCompassImages.Glyph;

final class BetterHudCompassCache {
    private static final String CACHE_PREFIX = BetterHudFrame.PREFIX + "0000000000000000";
    long tick = Long.MIN_VALUE;
    boolean visible;
    double yaw = Double.NaN;
    int heading = -1;
    int span;
    int used;
    final Glyph[] glyphs;
    final int[] positions;
    final int[] moves;
    final BetterHudFrame dial;
    final BetterHudFrame markers;
    final BetterHudPointers.Snapshot snapshot;
    PointedLocation[] targets;
    LocationWrapper location;

    BetterHudCompassCache(int length, int slots, int pointers, BetterHudPointers.Snapshot snapshot) {
        this.glyphs = new Glyph[length - 1];
        this.positions = new int[length - 1];
        this.moves = new int[slots];
        this.dial = slots == 0 ? null : new BetterHudFrame(CACHE_PREFIX, slots);
        this.markers = pointers == 0 ? null : new BetterHudFrame(CACHE_PREFIX, pointers);
        this.snapshot = snapshot;
    }
}
