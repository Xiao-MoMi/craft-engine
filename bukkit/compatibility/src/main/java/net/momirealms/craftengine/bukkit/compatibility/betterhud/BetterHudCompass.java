package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import kr.toxicity.hud.api.adapter.LocationWrapper;
import kr.toxicity.hud.api.compass.Compass;
import kr.toxicity.hud.api.configuration.HudObject;
import kr.toxicity.hud.api.player.HudPlayer;
import kr.toxicity.hud.api.player.PointedLocation;
import kr.toxicity.hud.api.update.UpdateEvent;
import kr.toxicity.hud.api.yaml.YamlObject;
import kr.toxicity.hud.location.GuiLocation;
import kr.toxicity.hud.location.PixelLocation;
import kr.toxicity.hud.placeholder.PlaceholderSource;
import kr.toxicity.hud.util.YamlsKt;
import net.momirealms.craftengine.bedrock.text.BetterHudFrame;
import net.momirealms.craftengine.bukkit.compatibility.betterhud.BetterHudCompassImages.Glyph;
import net.momirealms.craftengine.core.plugin.logger.PluginLogger;
import org.jetbrains.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

final class BetterHudCompass {
    private static final int POINTER_SLOTS = 8;
    private static final String CACHE_PREFIX = BetterHudFrame.PREFIX + "0000000000000000";
    private final HudObject.Identifier identifier;
    private final long period;
    private final Predicate<HudPlayer> visible;
    private final BetterHudCompassImages images;
    private final int length;
    private final int space;
    private final int origin;
    private final double scale;
    private final int firstSlot;
    private final int slots;
    private final int pointers;
    private final AtomicBoolean warned = new AtomicBoolean();

    static int length(YamlObject config) {
        return Math.clamp(config.getAsInt("length", 10), 10, 360);
    }

    @Nullable
    static BetterHudCompass compile(Compass compass, YamlObject config, File directory, Assets output) {
        try {
            if (!(compass instanceof PlaceholderSource source) || !config.getAsString("type", "").equalsIgnoreCase("circle")) {
                throw new IllegalArgumentException("Unsupported compass type");
            }
            return new BetterHudCompass(compass, source, config, directory, output);
        } catch (IOException | RuntimeException | LinkageError error) {
            output.warn("Skipping BetterHud compass " + compass.getName() + " (" + error + ")");
            return null;
        }
    }

    private BetterHudCompass(Compass compass, PlaceholderSource source, YamlObject config, File directory, Assets output) throws IOException {
        this.identifier = compass.identifier();
        this.period = compass.tick();
        this.visible = YamlsKt.toConditions(config, source).build(UpdateEvent.EMPTY)::invoke;
        this.length = length(config);
        this.space = Math.max(0, config.getAsInt("space", 2));
        GuiLocation gui = new GuiLocation(config.get("gui").asObject());
        PixelLocation pixel = new PixelLocation(config.get("pixel").asObject()).plus(PixelLocation.Companion.getHotBarHeight());
        int layer = config.getAsInt("layer", 0);
        YamlObject render = config.get("render-scale") instanceof YamlObject section ? section : null;
        this.origin = pixel.getX();
        this.scale = render == null ? 1 : render.getAsDouble("x", 1);
        double scaleY = render == null ? 1 : render.getAsDouble("y", 1);
        if (render != null && render.getAsBoolean("static-scale", false)) {
            output.warn("BetterHud compass " + compass.getName() + " uses static-scale, screen-dependent scaling is unavailable");
        }
        int available = output.remainingSlots();
        if (available <= 0 || pixel.getOpacity() <= 0 || this.scale <= 0 || scaleY <= 0) {
            throw new IllegalArgumentException("No available slots or invisible compass");
        }
        this.images = new BetterHudCompassImages(
                config,
                directory,
                output,
                this.length,
                pixel,
                this.scale,
                scaleY
        );
        int requested = this.images.slots(this.length);
        int markers = this.images.hasPointers() ? POINTER_SLOTS : 0;
        // 优先保留所有方向图标。超出帧预算时等距抽取链条，仍按完整跨度定位指示点。
        int minimum = Math.max(this.images.directions(), Math.min(requested, 1));
        if (available < minimum || requested + markers == 0) {
            throw new IllegalArgumentException("Insufficient direction slots or missing icons");
        }
        this.pointers = Math.min(markers, available - minimum);
        this.slots = Math.min(requested, available - this.pointers);
        if (this.slots < requested || this.pointers < markers) {
            output.warn("BetterHud compass " + compass.getName() + " exceeds the slot budget, using " + this.slots
                    + "/" + requested + " compass slots and " + this.pointers + "/" + markers + " pointer slots");
        }
        this.firstSlot = output.slot(gui.getX(), gui.getY(), layer);
        for (int i = 1; i < this.slots + this.pointers; i++) {
            output.slot(gui.getX(), gui.getY(), layer);
        }
    }

    HudObject.Identifier identifier() {
        return this.identifier;
    }

    void render(HudPlayer player, long tick, BetterHudFrame frame, Cache cache, PluginLogger logger) {
        if (BetterHudLayout.due(cache.tick, tick, this.period)) {
            cache.visible = this.visible.test(player);
            if (cache.visible) {
                LocationWrapper location = player.location();
                double yaw = location.yaw() % 360.0;
                if (yaw < 0) {
                    yaw += 360.0;
                }
                boolean turned = cache.yaw != yaw;
                if (turned) {
                    this.rotate(yaw, cache);
                    cache.yaw = yaw;
                }
                if (this.pointers > 0) {
                    cache.snapshot.request(player.getPointedLocation(), location.world(), tick);
                    if (turned || cache.location == null || cache.location.x() != location.x() || cache.location.z() != location.z()) {
                        cache.targets = null;
                    }
                    cache.location = location;
                }
            }
            cache.tick = tick;
        }
        if (cache.visible) {
            if (cache.dial != null) {
                frame.images(this.firstSlot, cache.dial);
            }
            if (cache.markers != null) {
                PointedLocation[] targets = cache.snapshot.current(cache.location.world());
                if (cache.targets != targets) {
                    cache.targets = targets;
                    if (targets.length > 0) {
                        this.mark(cache.location, cache.yaw, cache, logger);
                    }
                }
                if (targets.length > 0) {
                    frame.images(this.firstSlot + this.slots, cache.markers);
                }
            }
        }
    }

    private void rotate(double yaw, Cache cache) {
        double quarter = yaw / 90 * this.length;
        int heading = (int) Math.ceil(quarter);
        double shift = quarter - heading + 0.5;
        boolean changed = cache.heading != heading;
        if (changed) {
            this.position(heading, cache);
            cache.heading = heading;
        }
        for (int i = 0; i < cache.used; i++) {
            Glyph glyph = cache.glyphs[i];
            int move = (int) Math.round(shift * (2 * this.space + glyph.width()));
            if (changed || cache.moves[i] != move) {
                cache.moves[i] = move;
                this.draw(cache.dial, i, cache.positions[i] + move - cache.span / 2, glyph);
            }
        }
    }

    private void position(int heading, Cache cache) {
        if (cache.dial != null) {
            cache.dial.clear();
        }
        int span = -(this.images.maxWidth() / 2 + this.space);
        int used = 0;
        int chains = 0;
        // 上游每张图都有自己的前进量。缺图只占两侧间距，图标的 x 偏移会移动后续刻度。
        for (int i = 1; i < this.length; i++) {
            int level = Math.min(i, this.length - i);
            Glyph glyph = this.images.bearing(heading - i + this.length / 2, level);
            if (glyph != null) {
                span += glyph.x();
                cache.positions[used] = span + this.space;
                cache.glyphs[used] = glyph;
                if (glyph.chain()) {
                    chains++;
                }
                used++;
                span += glyph.width();
            }
            span += 2 * this.space;
        }
        cache.span = span;
        if (used > this.slots) {
            int keep = chains - (used - this.slots);
            int step = chains / 2;
            int output = 0;
            for (int i = 0; i < used; i++) {
                if (cache.glyphs[i].chain()) {
                    step += keep;
                    if (step < chains) {
                        continue;
                    }
                    step -= chains;
                }
                cache.glyphs[output] = cache.glyphs[i];
                cache.positions[output++] = cache.positions[i];
            }
            used = output;
        }
        cache.used = used;
    }

    private void mark(LocationWrapper location, double yaw, Cache cache, PluginLogger logger) {
        cache.markers.clear();
        double facing = (yaw > 90 ? yaw - 270 : yaw + 90) / 180;
        if (facing < 0) {
            facing += 2;
        }
        int slot = 0;
        for (PointedLocation target : cache.targets) {
            Glyph[] icons = this.images.pointer(target.icon());
            if (icons == null) {
                continue;
            }
            LocationWrapper point = target.location();
            double angle = Math.atan2(point.z() - location.z(), point.x() - location.x()) / Math.PI;
            if (angle < 0) {
                angle += 2;
            }
            double delta = angle - facing;
            if (Math.abs(delta) > 1) {
                delta -= Math.copySign(2, delta);
            }
            int level = (int) Math.ceil((this.length - Math.abs(delta * this.length)) / 2);
            if (level <= 0) {
                continue;
            }
            if (slot == this.pointers) {
                if (this.warned.compareAndSet(false, true)) {
                    logger.warn("BetterHud compass " + this.identifier + " has more than " + this.pointers
                            + " visible pointers on Bedrock. Extra pointers are omitted");
                }
                break;
            }
            Glyph glyph = icons[level];
            // 指示点由整条罗盘的末端回退，奇数宽度要分别按整数除法和向下取整计算。
            int move = (int) Math.round(delta * cache.span / 2 - cache.span / 2);
            int x = cache.span - cache.span / 2 + move - Math.floorDiv(glyph.x() + glyph.width(), 2) + glyph.x();
            this.draw(cache.markers, slot++, x, glyph);
        }
    }

    private void draw(BetterHudFrame frame, int slot, int x, Glyph glyph) {
        int left = this.origin + (int) Math.round((x - this.origin) * this.scale);
        frame.image(
                slot,
                left,
                glyph.y(),
                glyph.drawWidth(),
                glyph.drawHeight(),
                glyph.texture()
        );
    }

    interface Assets {
        int texture(BufferedImage image);

        int slot(double guiX, double guiY, int layer);

        int remainingSlots();

        void warn(String warning);
    }

    static final class Cache {
        private long tick = Long.MIN_VALUE;
        private boolean visible;
        private double yaw = Double.NaN;
        private int heading = -1;
        private int span;
        private int used;
        private final Glyph[] glyphs;
        private final int[] positions;
        private final int[] moves;
        private final BetterHudFrame dial;
        private final BetterHudFrame markers;
        private final BetterHudPointers.Snapshot snapshot;
        private PointedLocation[] targets;
        private LocationWrapper location;

        Cache(BetterHudCompass compass, BetterHudPointers.Snapshot snapshot) {
            this.glyphs = new Glyph[compass.length - 1];
            this.positions = new int[compass.length - 1];
            this.moves = new int[compass.slots];
            this.dial = compass.slots == 0 ? null : new BetterHudFrame(CACHE_PREFIX, compass.slots);
            this.markers = compass.pointers == 0 ? null : new BetterHudFrame(CACHE_PREFIX, compass.pointers);
            this.snapshot = snapshot;
        }
    }
}
