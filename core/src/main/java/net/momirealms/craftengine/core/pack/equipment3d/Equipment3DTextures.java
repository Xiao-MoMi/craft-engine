package net.momirealms.craftengine.core.pack.equipment3d;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.locale.TranslationManager;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

final class Equipment3DTextures {
    private final Key id;
    private final Key fallbackId;
    private final Set<String> fallbackLayers = new HashSet<>();
    private final List<Equipment3DModel.Texture> textures;
    private final Equipment3DImage[] images;
    private final Equipment3DImage[] snapshots;
    private final Animation[] animations;
    private final Map<String, Integer> indices;

    Equipment3DTextures(Key id, List<Equipment3DModel.Texture> textures) throws IOException {
        this.id = id;
        this.fallbackId = id.withSameNamespace(id.value() + "_fallback");
        this.textures = textures;
        this.indices = indexTextures(textures);
        this.images = new Equipment3DImage[textures.size()];
        this.animations = new Animation[textures.size()];
        for (int i = 0; i < textures.size(); i++) {
            Equipment3DModel.Texture texture = textures.get(i);
            if (texture.source() != null) {
                try {
                    this.images[i] = Equipment3DImage.decode(texture.source());
                } catch (IOException | IllegalArgumentException e) {
                    throw new IOException(TranslationManager.message("resource_pack.equipment3d.texture.decode", texture.name()), e);
                }
            }
        }
        this.snapshots = this.images.clone();
    }

    static Map<String, Integer> indexTextures(List<Equipment3DModel.Texture> textures) {
        Map<String, Integer> indices = new LinkedHashMap<>();
        for (Equipment3DModel.Texture texture : textures) {
            if (texture.source() != null && !texture.source().isBlank()) {
                indices.putIfAbsent(stripPng(texture.name()).toLowerCase(Locale.ROOT), texture.index());
            }
        }
        return indices;
    }

    void warn(String key, String... arguments) {
        CraftEngine.instance().logger().warn(this.id + " " + TranslationManager.message(key, arguments));
    }

    @Nullable
    Equipment3DImage image(int index) {
        return this.images[index];
    }

    @Nullable
    Equipment3DImage snapshot(int index) {
        return this.snapshots[index];
    }

    @Nullable
    Animation animation(int index) {
        return this.animations[index];
    }

    static String stripPng(String name) {
        return name.regionMatches(true, name.length() - 4, ".png", 0, 4) ? name.substring(0, name.length() - 4) : name;
    }

    static boolean isBase(String name) {
        String base = stripPng(name).toLowerCase(Locale.ROOT);
        return !base.endsWith("_e") && !base.endsWith("_t");
    }

    int emissiveIndex(int index) {
        return this.maskIndex(index, "_e");
    }

    int tintIndex(int index) {
        return this.maskIndex(index, "_t");
    }

    private int maskIndex(int index, String suffix) {
        String name = stripPng(this.textures.get(index).name()).toLowerCase(Locale.ROOT);
        Integer combined = this.indices.get(name + "_t_e");
        if (combined == null) {
            combined = this.indices.get(name + "_e_t");
        }
        return combined == null ? this.indices.getOrDefault(name + suffix, -1) : combined;
    }

    @Nullable
    Key writeFallback(Path folder, String layer) throws IOException {
        int index = fallbackIndex(this.indices, layer);
        if (this.fallbackLayers.add(layer)) {
            if (index < 0) {
                this.warn("resource_pack.equipment3d.texture.no_fallback", layer);
                return null;
            }
            Equipment3DImage image = this.snapshots[index];
            int[] stamped = image.pixels().clone();
            stamped[0] = Equipment3DProfile.neighbourLookup(layer) ? 0xfb0b2d0e : 0xfc0b2d0e;
            new Equipment3DImage(image.width(), image.height(), stamped).write(folder.resolve(this.fallbackId.value() + ".png"));
            image.write(folder.resolve(this.fallbackId.value() + "_2d.png"));
        }
        return index == -1 ? null : this.fallbackId;
    }

    static int fallbackIndex(Map<String, Integer> indices, String layer) {
        int index = findLayer(indices, layer);
        if (index != -1) {
            return index;
        }
        return switch (layer) {
            case "humanoid" -> findLayer(indices, "layer_1");
            case "humanoid_leggings" -> findLayer(indices, "layer_2");
            default -> -1;
        };
    }

    private static int findLayer(Map<String, Integer> indices, String layer) {
        String suffix = "_" + layer;
        for (Map.Entry<String, Integer> entry : indices.entrySet()) {
            if (entry.getKey().endsWith(suffix)) {
                return entry.getValue();
            }
        }
        return indices.getOrDefault(layer, -1);
    }

    BitSet prepare(List<Equipment3DModel.Face> faces) {
        BitSet used = new BitSet(this.images.length);
        for (Equipment3DModel.Face face : faces) {
            int index = face.texture();
            if (this.images[index] != null && !used.get(index) && isBase(this.textures.get(index).name())) {
                used.set(index);
            }
        }
        if (used.isEmpty()) {
            throw new IllegalArgumentException(TranslationManager.message("resource_pack.equipment3d.texture.no_base"));
        }
        for (int index = used.nextSetBit(0); index >= 0; index = used.nextSetBit(index + 1)) {
            JsonObject metadata = this.textures.get(index).mcmeta();
            if (this.animations[index] == null && metadata != null && metadata.get("animation") instanceof JsonObject animation) {
                this.animations[index] = this.parseAnimation(index, animation);
            }
        }
        return used;
    }

    private Animation parseAnimation(int index, JsonObject config) {
        Equipment3DImage image = this.images[index];
        String name = this.textures.get(index).name();
        int size = Math.min(image.width(), image.height());
        int width = positive(config.get("width"), config.has("height") ? image.width() : size, name);
        int height = positive(config.get("height"), config.has("width") ? image.height() : size, name);
        List<Frame> frames = this.split(index, width, height);
        int defaultTime = positive(config.get("frametime"), 1, name);
        JsonArray order = config.get("frames") instanceof JsonArray array ? array : null;
        int count = order == null ? frames.size() : order.size();
        if (count == 0 || count > 24000) {
            throw new IllegalArgumentException("The animation sequence of '" + name + "' must contain between 1 and 24000 entries");
        }
        List<Step> steps = new ArrayList<>(count);
        int duration = 0;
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
            if (frame < 0 || frame >= frames.size() || time > 24000 - duration) {
                throw new IllegalArgumentException("The animation of '" + name + "' has an out-of-range frame index or lasts longer than 24000 ticks");
            }
            duration += time;
            steps.add(new Step(frame, duration));
        }

        int first = steps.getFirst().frame();
        this.snapshots[index] = frames.get(first).snapshot();
        int e = this.emissiveIndex(index);
        int t = this.tintIndex(index);
        List<Frame> emissive = this.maskFrames(e, frames, first);
        List<Frame> tint = t == e ? emissive : this.maskFrames(t, frames, first);
        if (24000 % duration != 0) {
            this.warn("resource_pack.equipment3d.animation.clock_reset", name);
        }
        return new Animation(
                frames,
                steps,
                duration,
                GsonHelper.getAsBoolean(config.get("interpolate"), false),
                emissive,
                tint
        );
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

    @Nullable
    private List<Frame> maskFrames(int index, List<Frame> frames, int first) {
        if (index < 0) {
            return null;
        }
        Frame base = frames.getFirst();
        List<Frame> masks = this.split(index, base.width(), base.height());
        if (masks.size() != 1 && masks.size() != frames.size()) {
            throw new IllegalArgumentException(TranslationManager.message("resource_pack.equipment3d.texture.mask_frames", this.textures.get(index).name(), Integer.toString(frames.size())));
        }
        this.snapshots[index] = masks.get(masks.size() == 1 ? 0 : first).snapshot();
        return masks;
    }

    private List<Frame> split(int index, int width, int height) {
        Equipment3DImage image = this.images[index];
        int count = (image.width() / width) * (image.height() / height);
        if (image.width() % width != 0 || image.height() % height != 0 || count > 65536) {
            throw new IllegalArgumentException("The frame dimensions do not divide the texture '" + this.textures.get(index).name() + "' evenly, or it contains more than 65536 frames");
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

    record Frame(Equipment3DImage source, int offset, int width, int height) {
        Frame(Equipment3DImage image) {
            this(image, 0, image.width(), image.height());
        }

        private boolean visible(int x, int y) {
            return this.source.pixels()[this.offset + y * this.source.width() + x] >>> 24 != 0;
        }

        private Equipment3DImage snapshot() {
            if (this.width == this.source.width() && this.height == this.source.height()) {
                return this.source;
            }
            int[] pixels = new int[this.width * this.height];
            this.copyTo(pixels, 0);
            return new Equipment3DImage(this.width, this.height, pixels);
        }

        void copyTo(int[] output, int start) {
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

    // The shader only tests alpha > 0. Two bits per pixel let identical masks share a row range.
    static final class Mask {
        private static final int[] COLORS = {0xff000000, 0xffff0000, 0xff00ff00, 0xffffff00};
        private final long[] bits;
        private final int width;
        private final int height;

        Mask(@Nullable Frame emissive, @Nullable Frame tint) {
            Frame frame = emissive != null ? emissive : tint;
            this.width = frame.width();
            this.height = frame.height();
            this.bits = new long[Math.ceilDiv(this.width * this.height, 32)];
            int i = 0;
            for (int y = this.height - 1; y >= 0; y--) {
                for (int x = 0; x < this.width; x++, i++) {
                    int value = emissive != null && emissive.visible(x, y) ? 1 : 0;
                    if (tint != null && tint.visible(x, y)) {
                        value |= 2;
                    }
                    this.bits[i >> 5] |= (long) value << ((i & 31) * 2);
                }
            }
        }

        boolean empty() {
            for (long bits : this.bits) {
                if (bits != 0) {
                    return false;
                }
            }
            return true;
        }

        void copyRow(int[] output, int offset, int row, int left, int right) {
            int i = row * this.width + left;
            for (int x = left; x < right; x++, i++) {
                int value = (int) (this.bits[i >> 5] >>> ((i & 31) * 2));
                output[offset + x] = COLORS[value & 3];
            }
        }

        void copyTo(int[] output, int stride, int top) {
            for (int y = 0; y < this.height; y++) {
                this.copyRow(output, (top + y) * stride, y, 0, this.width);
            }
        }

        @Override
        public int hashCode() {
            return Arrays.hashCode(this.bits);
        }

        @Override
        public boolean equals(Object obj) {
            return obj instanceof Mask other && this.width == other.width && this.height == other.height && Arrays.equals(this.bits, other.bits);
        }
    }

    record Step(int frame, int end) {
    }

    record Animation(
            List<Frame> frames,
            List<Step> steps,
            int duration,
            boolean interpolate,
            @Nullable List<Frame> emissive,
            @Nullable List<Frame> tint
    ) {
    }
}
