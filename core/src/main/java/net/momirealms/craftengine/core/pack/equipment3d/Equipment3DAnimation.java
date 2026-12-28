package net.momirealms.craftengine.core.pack.equipment3d;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

public final class Equipment3DAnimation {
    static final int SHADER_CLOCK_PERIOD = 24000;

    private Equipment3DAnimation() {
    }

    public static List<Frame> animationFrames(Equipment3DImage image, JsonObject config, String name) {
        // 未指定帧尺寸时按短边切成方形，只指定一边时另一边取整张贴图的尺寸
        int shortSide = Math.min(image.width(), image.height());
        int frameWidth = positive(config.get("width"), config.has("height") ? image.width() : shortSide, name);
        int frameHeight = positive(config.get("height"), config.has("width") ? image.height() : shortSide, name);
        return split(image, frameWidth, frameHeight, name);
    }

    public static List<Step> parseSteps(JsonObject config, int frameCount, String name) {
        int defaultTime = positive(config.get("frametime"), 1, name);
        JsonArray order = config.get("frames") instanceof JsonArray array ? array : null;
        int count = order == null ? frameCount : order.size();
        if (count == 0 || count > SHADER_CLOCK_PERIOD) {
            throw new IllegalArgumentException("The animation sequence of '" + name + "' must contain between 1 and 24000 entries");
        }
        List<Step> steps = new ArrayList<>(count);
        int endTick = 0;
        for (int i = 0; i < count; i++) {
            int frame = i;
            int time = defaultTime;
            if (order != null) {
                JsonElement value = order.get(i);
                if (value instanceof JsonObject entry) {
                    time = positive(entry.get("time"), defaultTime, name);
                    value = entry.get("index");
                }
                if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber() || value.getAsDouble() != value.getAsInt()) {
                    throw new IllegalArgumentException("Frame indices in the animation of '" + name + "' must be integers");
                }
                frame = value.getAsInt();
            }
            if (frame < 0 || frame >= frameCount || time > SHADER_CLOCK_PERIOD - endTick) {
                throw new IllegalArgumentException("The animation of '" + name + "' has an out-of-range frame index or lasts longer than 24000 ticks");
            }
            // 着色器按累计结束时间查找当前帧，最后一步的结束时间就是动画周期
            endTick += time;
            steps.add(new Step(frame, endTick));
        }
        return steps;
    }

    private static int positive(JsonElement value, int fallback, String name) {
        if (value == null) {
            return fallback;
        }
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber() || value.getAsInt() < 1 || value.getAsInt() != value.getAsDouble()) {
            throw new IllegalArgumentException("Frame dimensions and durations in the animation of '" + name + "' must be positive integers");
        }
        return value.getAsInt();
    }

    static List<Frame> split(Equipment3DImage image, int width, int height, String name) {
        int count = (image.width() / width) * (image.height() / height);
        if (image.width() % width != 0 || image.height() % height != 0 || count > 65536) {
            throw new IllegalArgumentException("The frame dimensions do not divide the texture '" + name + "' evenly, or it contains more than 65536 frames");
        }
        if (count == 1) {
            return List.of(new Frame(image, 0, width, height));
        }
        List<Frame> frames = new ArrayList<>(count);
        for (int y = 0; y < image.height(); y += height) {
            for (int x = 0; x < image.width(); x += width) {
                frames.add(new Frame(image, y * image.width() + x, width, height));
            }
        }
        return frames;
    }

    public record Frame(Equipment3DImage source, int offset, int width, int height) {
        public Frame(Equipment3DImage image) {
            this(image, 0, image.width(), image.height());
        }

        boolean visible(int x, int y) {
            return this.source.pixels()[this.offset + y * this.source.width() + x] >>> 24 != 0;
        }

        public Equipment3DImage snapshot() {
            if (this.width == this.source.width() && this.height == this.source.height()) {
                return this.source;
            }
            int[] pixels = new int[this.width * this.height];
            this.copyTo(pixels, 0);
            return new Equipment3DImage(this.width, this.height, pixels);
        }

        public void copyTo(int[] output, int start) {
            int stride = this.source.width();
            if (this.width == stride) {
                System.arraycopy(this.source.pixels(), this.offset, output, start, this.width * this.height);
                return;
            }
            for (int y = 0; y < this.height; y++) {
                System.arraycopy(this.source.pixels(), this.offset + y * stride, output, start + y * this.width, this.width);
            }
        }

        void copyFlipped(int[] output, int stride, int top) {
            for (int y = 0; y < this.height; y++) {
                int row = this.offset + (this.height - 1 - y) * this.source.width();
                System.arraycopy(this.source.pixels(), row, output, (top + y) * stride, this.width);
            }
        }
    }

    public record Step(int frame, int end) {
    }
}
