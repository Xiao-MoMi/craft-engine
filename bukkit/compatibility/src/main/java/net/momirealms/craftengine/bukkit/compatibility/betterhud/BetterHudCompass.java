package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import kr.toxicity.hud.api.adapter.LocationWrapper;
import kr.toxicity.hud.api.adapter.WorldWrapper;
import kr.toxicity.hud.api.compass.Compass;
import kr.toxicity.hud.api.configuration.HudObject;
import kr.toxicity.hud.api.player.HudPlayer;
import kr.toxicity.hud.api.player.PointedLocation;
import kr.toxicity.hud.api.update.UpdateEvent;
import kr.toxicity.hud.api.yaml.YamlObject;
import kr.toxicity.hud.location.GuiLocation;
import kr.toxicity.hud.location.PixelLocation;
import kr.toxicity.hud.placeholder.PlaceholderSource;
import kr.toxicity.hud.shader.RenderScale;
import kr.toxicity.hud.util.YamlsKt;
import net.momirealms.craftengine.bedrock.text.BetterHudFrame;
import net.momirealms.craftengine.bukkit.compatibility.betterhud.BetterHudCompassImages.Glyph;
import net.momirealms.craftengine.bukkit.compatibility.betterhud.BetterHudLayout.Scale;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.plugin.logger.PluginLogger;
import net.momirealms.craftengine.core.world.World;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

final class BetterHudCompass implements BetterHudRenderEntry.Definition {
    private static final int POINTER_SLOTS = 8;
    private final HudObject.Identifier identifier;
    private final BetterHudDiagnostic diagnostic;
    private final long period;
    private final Predicate<HudPlayer> visible;
    private final BetterHudCompassImages images;
    private final int length;
    private final int space;
    private final int origin;
    private final double scale;
    private final int firstSlot;
    private final Slots slots;
    private final AtomicBoolean warned = new AtomicBoolean();

    static int length(YamlObject config) {
        return Math.clamp(config.getAsInt("length", 10), 10, 360);
    }

    static BetterHudCompass compile(Compass compass, PlaceholderSource source, YamlObject config, File directory, Assets output) throws IOException {
        if (!config.getAsString("type", "").equalsIgnoreCase("circle")) {
            throw new IllegalArgumentException("Unsupported compass type");
        }
        return new BetterHudCompass(compass, source, config, directory, output);
    }

    private BetterHudCompass(Compass compass, PlaceholderSource source, YamlObject config, File directory, Assets output) throws IOException {
        this.identifier = compass.identifier();
        this.diagnostic = new BetterHudDiagnostic("compass " + compass.getName());
        this.period = compass.tick();
        this.visible = YamlsKt.toConditions(config, source).build(UpdateEvent.EMPTY)::invoke;
        this.length = length(config);
        this.space = Math.max(0, config.getAsInt("space", 2));
        GuiLocation gui = new GuiLocation(config.get("gui").asObject());
        PixelLocation pixel = new PixelLocation(config.get("pixel").asObject()).plus(PixelLocation.Companion.getHotBarHeight());
        int layer = config.getAsInt("layer", 0);
        Scale render = output.scale(RenderScale.Companion.fromConfig(pixel, config).getScale(), "compass " + compass.getName());
        this.origin = pixel.getX();
        this.scale = render.horizontal();
        int available = output.remainingSlots();
        if (available <= 0 || pixel.getOpacity() <= 0) {
            throw new IllegalArgumentException("No available slots or invisible compass");
        }
        this.images = new BetterHudCompassImages(
                config,
                directory,
                output,
                this.length,
                pixel,
                this.scale,
                render.vertical()
        );
        int requested = this.images.slots(this.length);
        int markers = this.images.hasPointers() ? POINTER_SLOTS : 0;
        this.slots = Slots.allocate(available, requested, this.images.directions(), markers);
        if (this.slots.dial < requested || this.slots.pointers < markers) {
            output.warn("BetterHud compass " + compass.getName() + " exceeds the slot budget, using " + this.slots.dial + "/" + requested + " compass slots and " + this.slots.pointers + "/" + markers + " pointer slots");
        }
        this.firstSlot = output.slot(gui.getX(), gui.getY(), layer);
        for (int i = 1; i < this.slots.dial + this.slots.pointers; i++) {
            output.slot(gui.getX(), gui.getY(), layer);
        }
    }

    record Slots(int dial, int pointers) {
        static Slots allocate(int available, int requested, int directions, int markers) {
            // 保留可见方向图标，剩余槽位先分给指示点，最后分给可等距抽取的链条。
            int minimum = Math.max(1, directions);
            if (available < minimum || requested + markers == 0) {
                throw new IllegalArgumentException("Insufficient direction slots or missing icons");
            }
            int pointers = Math.min(markers, available - Math.min(requested, minimum));
            return new Slots(Math.min(requested, available - pointers), pointers);
        }
    }

    @Override
    public BetterHudDiagnostic diagnostic() {
        return this.diagnostic;
    }

    @Override
    public BetterHudRenderEntry create(BetterHudRenderSession session) {
        BetterHudCompassCache cache = new BetterHudCompassCache(this.length, this.slots.dial, this.slots.pointers, session.pointers());
        return (viewer, player, tick, frame, logger) -> this.render(viewer, player, tick, frame, cache, logger);
    }

    private void render(
            Player viewer,
            HudPlayer player,
            long tick,
            BetterHudFrame frame,
            BetterHudCompassCache cache,
            PluginLogger logger
    ) {
        if (BetterHudLayout.due(cache.tick, tick, this.period)) {
            cache.visible = this.visible.test(player);
            if (cache.visible) {
                float rotation = viewer.yRot();
                double yaw = rotation % 360.0;
                if (yaw < 0) {
                    yaw += 360.0;
                }
                boolean turned = cache.yaw != yaw;
                if (turned) {
                    this.rotate(yaw, cache);
                    cache.yaw = yaw;
                }
                if (this.slots.pointers > 0) {
                    World world = viewer.clientSideWorld();
                    if (world == null) {
                        return;
                    }
                    LocationWrapper previous = cache.location;
                    String name = world.name();
                    WorldWrapper dimension = previous != null && previous.world().name().equals(name) ? previous.world() : new WorldWrapper(name);
                    cache.snapshot.request(player.getPointedLocation(), dimension, tick);
                    double x = viewer.x();
                    double z = viewer.z();
                    if (turned || previous == null || previous.world() != dimension || previous.x() != x || previous.z() != z) {
                        cache.targets = null;
                        cache.location = new LocationWrapper(
                                dimension,
                                x,
                                viewer.y(),
                                z,
                                viewer.xRot(),
                                rotation
                        );
                    }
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
                    frame.images(this.firstSlot + this.slots.dial, cache.markers);
                }
            }
        }
    }

    private void rotate(double yaw, BetterHudCompassCache cache) {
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

    private void position(int heading, BetterHudCompassCache cache) {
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
        if (used > this.slots.dial) {
            int keep = chains - (used - this.slots.dial);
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

    private void mark(LocationWrapper location, double yaw, BetterHudCompassCache cache, PluginLogger logger) {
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
            if (slot == this.slots.pointers) {
                if (this.warned.compareAndSet(false, true)) {
                    logger.warn("BetterHud compass " + this.identifier + " has more than " + this.slots.pointers + " visible pointers on Bedrock. Extra pointers are omitted");
                }
                break;
            }
            Glyph glyph = icons[level];
            // 指示点由整条罗盘的末端回退，奇数宽度要分别按整数除法和向下取整计算。
            int move = (int) Math.round(delta * cache.span / 2.0 - cache.span / 2.0);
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
        Scale scale(RenderScale.Scale render, String name);

        int texture(BufferedImage image);

        int slot(double guiX, double guiY, int layer);

        int remainingSlots();

        void warn(String warning);
    }
}
