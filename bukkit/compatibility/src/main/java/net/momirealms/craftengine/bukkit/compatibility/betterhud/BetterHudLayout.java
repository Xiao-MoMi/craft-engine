package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import kr.toxicity.hud.api.listener.HudListener;
import kr.toxicity.hud.api.player.HudPlayer;
import net.momirealms.craftengine.bedrock.text.BetterHudFrame;
import net.momirealms.craftengine.core.plugin.logger.PluginLogger;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import java.util.function.ToIntFunction;

record BetterHudLayout(
        int x,
        int y,
        int width,
        Align align,
        List<Offset> offsets,
        Animation animation,
        List<Layer> layers,
        Predicate<HudPlayer> visible,
        long interval,
        BetterHudDiagnostic diagnostic
) {
    void render(HudPlayer player, long tick, BetterHudFrame frame, BetterHudLayoutCache cache, PluginLogger logger) {
        int index = this.animation.index(tick, this.offsets.size());
        Offset offset = this.offsets.get(index);
        if (!offset.visible) {
            return;
        }
        BetterHudLayoutState state = cache.state(index);
        boolean update = due(state.last, tick, this.interval);
        if (update) {
            state.visible = this.visible.test(player);
            state.last = tick;
            if (!state.visible) {
                state.hide(cache.shared);
            }
        }
        if (!state.visible) {
            return;
        }
        BetterHudLayerCache[] entries = cache.shared == null ? state.entries : cache.shared;
        int timed = 0;
        for (int i = 0; i < this.layers.size(); i++) {
            Layer layer = this.layers.get(i);
            Position position = layer.position();
            BetterHudLayerCache entry = entries[i];
            if (entry == null) {
                entry = state.entries[timed++];
            }
            try {
                if (update || entry.last < 0 || position.follow != null) {
                    entry.update(layer, player, tick, update);
                }
                if (entry.content != null) {
                    entry.content.draw(
                            frame,
                            position.slot,
                            this.x + position.x + offset.x,
                            this.y + position.y + offset.y,
                            this.align,
                            this.width,
                            position.scale,
                            offset
                    );
                }
            } catch (RuntimeException failure) {
                entry.reset();
                position.diagnostic.report(logger, failure);
            }
        }
    }

    static boolean due(long previous, long tick, long interval) {
        return interval == 1 || previous < 0 || tick < previous || (interval > 1 && tick / interval != previous / interval);
    }

    record Animation(boolean once, long step) {
        static final Animation PLAY_ONCE = new Animation(true, 1);

        static Animation loop(int refreshTicks, long tickSpeed) {
            long step = tickSpeed > 0 && refreshTicks > 0 && refreshTicks % tickSpeed == 0 ? refreshTicks / tickSpeed : 1;
            return new Animation(false, step);
        }

        int index(long tick, int size) {
            if (size == 1) {
                return 0;
            }
            if (this.once) {
                return (int) Math.min(tick, size - 1);
            }
            // 仅在每次刷新恰好跨过整轮动画时改为每次推进一帧，避免始终采到同一帧。
            long phase = this.step >= size && this.step % size == 0 ? tick / this.step : tick;
            return (int) (phase % size);
        }
    }

    record Hud(Predicate<HudPlayer> visible, List<BetterHudLayout> layouts, BetterHudDiagnostic diagnostic) implements BetterHudRenderEntry.Definition {

        @Override
        public BetterHudRenderEntry create(BetterHudRenderSession session) {
            BetterHudLayoutCache[] caches = new BetterHudLayoutCache[this.layouts.size()];
            return (viewer, player, tick, frame, logger) -> this.render(player, tick, frame, caches, logger);
        }

        private void render(HudPlayer player, long tick, BetterHudFrame frame, BetterHudLayoutCache[] caches, PluginLogger logger) {
            if (!this.visible.test(player)) {
                Arrays.fill(caches, null);
                return;
            }
            for (int i = 0; i < this.layouts.size(); i++) {
                BetterHudLayout layout = this.layouts.get(i);
                if (caches[i] == null) {
                    caches[i] = new BetterHudLayoutCache(layout);
                }
                try {
                    layout.render(player, tick, frame, caches[i], logger);
                } catch (RuntimeException failure) {
                    caches[i] = null;
                    layout.diagnostic.report(logger, failure);
                }
            }
        }
    }

    enum Align {
        LEFT, CENTER, RIGHT;

        int shift(int difference) {
            return switch (this) {
                case LEFT -> 0;
                case CENTER -> difference / 2;
                case RIGHT -> difference;
            };
        }
    }

    record Offset(int x, int y, boolean visible, int pivot, @Nullable Int2IntMap textures) {
        int texture(int id) {
            return this.textures == null ? id : this.textures.getOrDefault(id, id);
        }
    }

    record Scale(double horizontal, double vertical) {
        int positionX(int local, Offset offset) {
            // 与 BetterHud 着色器一致，先扣除布局偏移再缩放，避免分别舍入引入 1px 误差。
            return this.x(local - offset.pivot);
        }

        int x(int pixels) {
            return this.horizontal == 1 ? pixels : (int) Math.round(pixels * this.horizontal);
        }

        int y(int pixels) {
            return this.vertical == 1 ? pixels : (int) Math.round(pixels * this.vertical);
        }
    }

    record Follow(Function<HudPlayer, HudPlayer> lookup, boolean cancel) {

        @Nullable
        HudPlayer resolve(HudPlayer viewer) {
            HudPlayer target = this.lookup.apply(viewer);
            return target == null && !this.cancel ? viewer : target;
        }
    }

    record Position(
            int slot,
            int x,
            int y,
            Predicate<HudPlayer> visible,
            long interval,
            @Nullable Follow follow,
            BetterHudDiagnostic diagnostic,
            Scale scale
    ) {
    }

    interface Layer {
        Position position();

        @Nullable
        Content evaluate(HudPlayer viewer, HudPlayer target, long tick, BetterHudLayerCache cache);
    }

    interface Content {
        void draw(
                BetterHudFrame frame,
                int slot,
                int x,
                int y,
                Align align,
                int width,
                Scale scale,
                Offset offset
        );
    }

    record Head(Position position, int size, Align align) implements Layer, Content {
        @Override
        public Content evaluate(HudPlayer viewer, HudPlayer target, long tick, BetterHudLayerCache cache) {
            return this;
        }

        @Override
        public void draw(
                BetterHudFrame frame,
                int slot,
                int x,
                int y,
                Align groupAlign,
                int width,
                Scale scale,
                Offset offset
        ) {
            frame.image(
                    slot,
                    x + scale.positionX(groupAlign.shift(width - this.size) - this.align.shift(this.size), offset),
                    y,
                    scale.x(this.size),
                    scale.y(this.size),
                    0
            );
        }
    }

    record Picture(int texture, int width, int height, int xOffset, double bitmapWidth) implements Content {
        static final Picture EMPTY = new Picture(0, 0, 0, 0);

        Picture(int texture, double bitmapWidth, int height, int xOffset) {
            this(texture, (int) Math.round(bitmapWidth), height, xOffset, bitmapWidth);
        }

        int drawWidth(Scale scale) {
            // 排版使用整数步进，位图几何宽度则在应用着色器缩放之后才舍入。
            return scale.horizontal == 1 ? this.width : (int) Math.round(this.bitmapWidth * scale.horizontal);
        }

        @Override
        public void draw(
                BetterHudFrame frame,
                int slot,
                int x,
                int y,
                Align align,
                int width,
                Scale scale,
                Offset offset
        ) {
            this.drawAt(
                    frame,
                    slot,
                    x,
                    y,
                    align.shift(width - this.width),
                    scale,
                    offset
            );
        }

        void drawAt(
                BetterHudFrame frame,
                int slot,
                int x,
                int y,
                int localX,
                Scale scale,
                Offset offset
        ) {
            frame.image(
                    slot,
                    x + scale.positionX(localX + this.xOffset, offset),
                    y,
                    this.drawWidth(scale),
                    scale.y(this.height),
                    offset.texture(this.texture)
            );
        }
    }

    record Child(Predicate<HudPlayer> condition, Pictures pictures) {
    }

    record Pictures(List<Picture> frames, Animation animation, @Nullable Function<HudPlayer, String> key, Map<String, Pictures> children, List<Child> rules) {

        Pictures select(HudPlayer viewer) {
            Pictures selected = this.key == null ? this : this.children.getOrDefault(this.key.apply(viewer), this);
            for (int i = 0; i < selected.rules.size(); i++) {
                Child child = selected.rules.get(i);
                if (child.condition.test(viewer)) {
                    return child.pictures.select(viewer);
                }
            }
            return selected;
        }
    }

    record Stacking(ToDoubleFunction<HudPlayer> amount, @Nullable ToIntFunction<HudPlayer> maximum, int capacity, int space, boolean reversed) {
    }

    record Tint(Predicate<HudPlayer> condition, Pictures pictures) {
    }

    record Image(
            Position position,
            Pictures pictures,
            @Nullable HudListener listener,
            boolean clearListener,
            boolean single,
            @Nullable Stacking stacking,
            List<Tint> tints
    ) implements Layer {
        @Override
        @Nullable
        public Content evaluate(HudPlayer viewer, HudPlayer target, long tick, BetterHudLayerCache cache) {
            Pictures root = this.pictures;
            for (int i = 0; i < this.tints.size(); i++) {
                Tint tint = this.tints.get(i);
                if (tint.condition.test(target)) {
                    root = tint.pictures;
                    break;
                }
            }
            Pictures selected = root.select(viewer);
            List<Picture> frames = selected.frames;
            if (this.stacking != null) {
                double amount = this.stacking.amount.applyAsDouble(viewer);
                int count = this.stacking.maximum != null ? Math.max(1, this.stacking.maximum.applyAsInt(viewer)) : (int) Math.ceil(amount);
                if (count > 1) {
                    if (amount <= 0) {
                        return null;
                    }
                    if (count > this.stacking.capacity) {
                        throw new IllegalArgumentException("Stack exceeds " + this.stacking.capacity + " reserved image slots");
                    }
                    if (cache.stack == null) {
                        cache.stack = new BetterHudImageStack(this.stacking.capacity);
                    }
                    cache.stack.update(frames, this.stacking, count, amount, this.position.x);
                    return cache.stack;
                }
            }
            int last = frames.size() - 1;
            double progress = this.listener == null ? -1 : this.listener.getValue(target);
            long step = Math.round(Math.min(1, progress) * last);
            int index = step >= 0 ? (int) step : (this.single ? 0 : selected.animation.index(tick, frames.size()));
            return frames.get(index);
        }
    }

    record Text(Position position, Function<HudPlayer, String> value, BetterHudText layout, ToIntFunction<HudPlayer> color, @Nullable Content fixed) implements Layer {
        @Override
        @Nullable
        public Content evaluate(HudPlayer viewer, HudPlayer target, long tick, BetterHudLayerCache cache) {
            if (this.fixed != null) {
                return this.fixed;
            }
            String raw = this.value.apply(target);
            int style = this.color.applyAsInt(target);
            if (style == cache.color && raw.equals(cache.raw)) {
                return cache.content;
            }
            Content content = this.layout.prepare(raw, style, cache.content);
            cache.raw = raw;
            cache.color = style;
            return content;
        }
    }
}
