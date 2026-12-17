package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import kr.toxicity.hud.api.configuration.HudObject;
import kr.toxicity.hud.api.listener.HudListener;
import kr.toxicity.hud.api.player.HudPlayer;
import net.momirealms.craftengine.bedrock.text.BetterHudFrame;
import net.momirealms.craftengine.core.plugin.logger.PluginLogger;
import net.momirealms.craftengine.core.util.DefaultStringReader;
import org.jetbrains.annotations.Nullable;

import java.text.DecimalFormat;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
        Diagnostic diagnostic
) {
    void render(HudPlayer player, long tick, BetterHudFrame frame, Cache cache, PluginLogger logger) {
        int index = this.animation.index(tick, this.offsets.size());
        Offset offset = this.offsets.get(index);
        if (!offset.visible) {
            return;
        }
        State state = cache.state(index);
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
        LayerCache[] entries = cache.shared == null ? state.entries : cache.shared;
        int timed = 0;
        for (int i = 0; i < this.layers.size(); i++) {
            Layer layer = this.layers.get(i);
            Position position = layer.position();
            LayerCache entry = entries[i];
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
            } catch (RuntimeException | LinkageError failure) {
                entry.reset();
                position.diagnostic.report(logger, failure);
            }
        }
    }

    static boolean due(long previous, long tick, long interval) {
        return interval == 1 || previous < 0 || tick < previous || (interval > 1 && tick / interval != previous / interval);
    }

    static final class Diagnostic {
        private final String name;
        private long next;

        Diagnostic(String name) {
            this.name = name;
        }

        synchronized void report(PluginLogger logger, Throwable failure) {
            long now = System.currentTimeMillis();
            if (now >= this.next) {
                this.next = now + 60_000;
                logger.warn("Skipped BetterHud " + this.name + " on Bedrock", failure);
            }
        }
    }

    static final class Cache {
        private final State[] states;
        private final LayerCache[] shared;
        private final int timed;

        Cache(BetterHudLayout layout) {
            int size = layout.layers.size();
            int frames = layout.offsets.size();
            int timed = size;
            LayerCache[] shared = null;
            // 布局限制刷新时，每帧都要保留上次的图层内容。仅布局和图层均逐 tick 求值时才可跨帧复用。
            if (frames > 1 && layout.interval == 1) {
                for (int i = 0; i < size; i++) {
                    if (layout.layers.get(i).position().interval != 1) {
                        continue;
                    }
                    if (shared == null) {
                        shared = new LayerCache[size];
                    }
                    shared[i] = new LayerCache();
                    timed--;
                }
            }
            this.shared = shared;
            this.timed = timed;
            this.states = new State[timed == 0 ? 1 : frames];
        }

        private State state(int index) {
            int slot = this.states.length == 1 ? 0 : index;
            State state = this.states[slot];
            if (state == null) {
                state = new State(this.timed);
                this.states[slot] = state;
            }
            return state;
        }
    }

    private static final class State {
        private final LayerCache[] entries;
        private long last = -1;
        private boolean visible;

        private State(int size) {
            this.entries = new LayerCache[size];
            for (int i = 0; i < size; i++) {
                this.entries[i] = new LayerCache();
            }
        }

        private void hide(@Nullable LayerCache[] shared) {
            for (LayerCache entry : this.entries) {
                entry.reset();
            }
            if (shared != null) {
                for (LayerCache entry : shared) {
                    if (entry != null) {
                        entry.reset();
                    }
                }
            }
        }
    }

    static final class LayerCache {
        private long last = -1;
        private UUID target;
        private Content content;
        private String raw;
        private int color;
        private Stack stack;

        private void update(Layer layer, HudPlayer player, long tick, boolean update) {
            Position position = layer.position();
            HudPlayer target = player;
            if (position.follow != null) {
                target = position.follow.resolve(player);
                if (target == null) {
                    this.reset();
                    return;
                }
                UUID id = target.uuid();
                if (!id.equals(this.target)) {
                    this.reset();
                    this.target = id;
                }
            }
            if (this.last >= 0 && (!update || !due(this.last, tick, position.interval))) {
                return;
            }
            if (position.visible.test(target)) {
                this.content = layer.evaluate(player, target, tick, this);
            } else {
                this.raw = null;
                this.content = null;
                if (layer instanceof Image image && image.clearListener && image.listener != null) {
                    image.listener.clear(player);
                }
            }
            this.last = tick;
        }

        private void reset() {
            this.last = -1;
            this.target = null;
            this.raw = null;
            this.content = null;
        }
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

    record Hud(HudObject.Identifier identifier, Predicate<HudPlayer> visible, List<BetterHudLayout> layouts) {

        void render(HudPlayer player, long tick, BetterHudFrame frame, Cache[] caches, PluginLogger logger) {
            if (!this.visible.test(player)) {
                Arrays.fill(caches, null);
                return;
            }
            for (int i = 0; i < this.layouts.size(); i++) {
                BetterHudLayout layout = this.layouts.get(i);
                if (caches[i] == null) {
                    caches[i] = new Cache(layout);
                }
                try {
                    layout.render(player, tick, frame, caches[i], logger);
                } catch (RuntimeException | LinkageError failure) {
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
            Diagnostic diagnostic,
            Scale scale
    ) {
    }

    interface Layer {
        Position position();

        @Nullable
        Content evaluate(HudPlayer viewer, HudPlayer target, long tick, LayerCache cache);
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
        public Content evaluate(HudPlayer viewer, HudPlayer target, long tick, LayerCache cache) {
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

    private static final class Stack implements Content {
        private final Picture[] pictures;
        private int count;
        private int width;
        private int offset;
        private int gap;

        private Stack(int capacity) {
            this.pictures = new Picture[capacity];
        }

        private void update(List<Picture> frames, Stacking stack, int count, double amount, int origin) {
            this.count = count;
            this.width = 0;
            this.gap = stack.space - 1;
            int pixel = 0;
            for (int i = 0; i < count; i++) {
                int index = stack.reversed ? count - i - 1 : i;
                long step = Math.round((amount - index - 0.1) * frames.size());
                Picture picture = frames.get(Math.clamp(step, 0, frames.size() - 1));
                this.pictures[i] = picture;
                this.width += this.gap + picture.width;
                int candidate = picture == Picture.EMPTY ? 0 : origin + picture.xOffset;
                if (Math.abs(candidate) >= Math.abs(pixel)) {
                    pixel = candidate;
                }
            }
            this.offset = pixel - origin;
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
            int left = this.offset + align.shift(width - this.width);
            for (int i = 0; i < this.count; i++) {
                Picture picture = this.pictures[i];
                left += this.gap;
                frame.image(
                        slot + i,
                        x + scale.positionX(left, offset),
                        y,
                        picture.drawWidth(scale),
                        scale.y(picture.height),
                        offset.texture(picture.texture)
                );
                left += picture.width;
            }
        }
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
        public Content evaluate(HudPlayer viewer, HudPlayer target, long tick, LayerCache cache) {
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
                        cache.stack = new Stack(this.stacking.capacity);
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

    static final class NumberFormatter {
        private static final Pattern TOKENS = Pattern.compile("§(?:#[0-9a-fA-F]{6}|.)|<[/!#\\w][^<>]*>|[0-9]+(?:\\.[0-9]+)?");
        private final DoubleUnaryOperator equation;
        private final DecimalFormat format;

        NumberFormatter(DoubleUnaryOperator equation, DecimalFormat format) {
            this.equation = equation;
            this.format = (DecimalFormat) format.clone();
        }

        String apply(String text) {
            for (int i = 0; i < text.length(); i++) {
                if (DefaultStringReader.isNumber(text.charAt(i))) {
                    return this.formatNumbers(text);
                }
            }
            return text;
        }

        private String formatNumbers(String text) {
            Matcher matcher = TOKENS.matcher(text);
            StringBuilder result = null;
            int start = 0;
            while (matcher.find()) {
                // 样式已经转成基岩版颜色码，保留颜色码和未解析标签中的数字。
                char first = text.charAt(matcher.start());
                if (first == '§' || first == '<') {
                    continue;
                }
                String original = matcher.group();
                String replacement;
                try {
                    double value = this.equation.applyAsDouble(Double.parseDouble(original));
                    synchronized (this.format) {
                        replacement = this.format.format(value);
                    }
                } catch (RuntimeException ignored) {
                    continue;
                }
                if (!original.equals(replacement)) {
                    if (result == null) {
                        result = new StringBuilder(text.length());
                    }
                    result.append(text, start, matcher.start()).append(replacement);
                    start = matcher.end();
                }
            }
            return result == null ? text : result.append(text, start, text.length()).toString();
        }
    }

    record Text(Position position, Function<HudPlayer, String> value, BetterHudText layout, ToIntFunction<HudPlayer> color, @Nullable Content fixed) implements Layer {
        @Override
        @Nullable
        public Content evaluate(HudPlayer viewer, HudPlayer target, long tick, LayerCache cache) {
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
