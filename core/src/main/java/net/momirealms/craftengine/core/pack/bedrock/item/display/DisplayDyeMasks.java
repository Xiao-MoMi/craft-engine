package net.momirealms.craftengine.core.pack.bedrock.item.display;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectRBTreeMap;
import net.momirealms.craftengine.core.pack.bedrock.texture.TextureData;
import net.momirealms.craftengine.core.util.PngOptimizer;
import net.momirealms.craftengine.core.util.VectorUtils;
import org.jetbrains.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.BitSet;

import static net.momirealms.craftengine.core.pack.bedrock.texture.JavaPackTextureSource.WHITE;

public record DisplayDyeMasks(TextureData texture, BitSet coverage) {

    record MaskKey(TextureData texture, BitSet coverage, int maxLayers, @Nullable Crop crop) {
        Int2ObjectMap<Layer> write(Output output, @Nullable Int2IntMap palette) throws IOException {
            // 缓存按原图和裁剪位置复用，只有未命中时才创建子图视图。
            TextureData data = this.texture;
            if (this.crop != null) {
                BufferedImage image = data.image().getSubimage(this.crop.left, this.crop.top, this.crop.width, this.crop.height);
                data = new TextureData(image, null);
            }
            return new DisplayDyeMasks(data, this.coverage).writeLayers(output, this.maxLayers, palette, this);
        }
    }

    static MaskKey displayKey(TextureData texture, JsonArray bones, int maxLayers, @Nullable DisplayDyeMasks prepared) {
        int width = texture.image().getWidth();
        int height = texture.image().getHeight();
        Crop crop = texture.animation() == null ? findCrop(bones, width, height) : null;
        if (prepared != null && crop == null) {
            return new MaskKey(texture, prepared.coverage, maxLayers, null);
        }
        int stride = crop == null ? width : crop.width;
        int offset = crop == null ? 0 : crop.top * stride + crop.left;
        BitSet coverage = new BitSet(stride * (crop == null ? height : crop.height));
        for (JsonElement bone : bones) {
            JsonArray cubes = bone.getAsJsonObject().getAsJsonArray("cubes");
            if (cubes == null) {
                continue;
            }
            for (JsonElement cube : cubes) {
                for (JsonElement value : cube.getAsJsonObject().getAsJsonObject("uv").asMap().values()) {
                    Region.of(value.getAsJsonObject(), width, height).cover(coverage, stride, offset);
                }
            }
        }
        return new MaskKey(texture, coverage, maxLayers, crop);
    }

    @Nullable
    private static Crop findCrop(JsonArray bones, int width, int height) {
        int left = width;
        int top = height;
        int right = 0;
        int bottom = 0;
        for (JsonElement bone : bones) {
            JsonArray cubes = bone.getAsJsonObject().getAsJsonArray("cubes");
            if (cubes == null) {
                continue;
            }
            for (JsonElement cube : cubes) {
                for (JsonElement value : cube.getAsJsonObject().getAsJsonObject("uv").asMap().values()) {
                    Region region = Region.of(value.getAsJsonObject(), width, height);
                    if (!region.inBounds) {
                        return null;
                    }
                    left = Math.min(left, region.left);
                    top = Math.min(top, region.top);
                    right = Math.max(right, region.right);
                    bottom = Math.max(bottom, region.bottom);
                    if (left <= 1 && top <= 1 && right >= width - 1 && bottom >= height - 1) {
                        return null;
                    }
                }
            }
        }
        // 所有色阶共用同一组 UV，裁剪边界多留一个采样像素。越界 UV 可能与合法 UV 具有相同的 coverage。
        if (right == 0) {
            return null;
        }
        left = Math.max(0, left - 1);
        top = Math.max(0, top - 1);
        right = Math.min(width, right + 1);
        bottom = Math.min(height, bottom + 1);
        return new Crop(left, top, right - left, bottom - top);
    }

    static boolean cover(BitSet coverage, JsonObject face, int width, int height) {
        Region region = Region.of(face, width, height);
        region.cover(coverage, width, 0);
        return region.inBounds;
    }

    private record Region(int left, int top, int right, int bottom, boolean inBounds) {
        private void cover(BitSet coverage, int stride, int offset) {
            for (int y = this.top; y < this.bottom; y++) {
                int row = y * stride - offset;
                coverage.set(row + this.left, row + this.right);
            }
        }

        private static Region of(JsonObject face, int width, int height) {
            JsonArray uv = face.getAsJsonArray("uv");
            JsonArray size = face.getAsJsonArray("uv_size");
            double u = uv.get(0).getAsDouble();
            double v = uv.get(1).getAsDouble();
            double endU = u + size.get(0).getAsDouble();
            double endV = v + size.get(1).getAsDouble();
            int left = firstPixel(u, endU, width);
            int top = firstPixel(v, endV, height);
            boolean inBounds = Math.min(u, endU) >= 0 && Math.max(u, endU) <= 16 && Math.min(v, endV) >= 0 && Math.max(v, endV) <= 16;
            return new Region(left, top, endPixel(u, endU, width, left), endPixel(v, endV, height, top), inBounds);
        }
    }

    record Crop(int left, int top, int width, int height) {
    }

    private static int firstPixel(double start, double end, int size) {
        return Math.clamp((int) Math.floor(Math.min(start, end) * size / 16), 0, size - 1);
    }

    private static int endPixel(double start, double end, int size, int first) {
        return Math.clamp((int) Math.ceil(Math.max(start, end) * size / 16), first + 1, size);
    }

    public Int2ObjectMap<Layer> write(String prefix, String directory, JsonObject textures, Path root, int maxLayers) throws IOException {
        return this.writeLayers(new Output(prefix, directory, textures, root), maxLayers, null, null);
    }

    private Int2ObjectMap<Layer> writeLayers(Output output, int maxLayers, @Nullable Int2IntMap prepared, @Nullable MaskKey display) throws IOException {
        int width = this.texture.image().getWidth();
        int height = this.texture.image().getHeight();
        int[] source = new int[width * height];
        Int2IntMap palette = prepared == null ? this.palette(maxLayers, source) : prepared;
        BufferedImage original = display == null ? this.texture.image() : display.texture.image();
        Int2ObjectMap<Layer> layers = new Int2ObjectRBTreeMap<>();
        for (int shade : palette.values()) {
            if (!layers.containsKey(shade)) {
                layers.put(shade, new Layer(original.getWidth(), original.getHeight(), display != null, display == null ? null : display.crop));
            }
        }
        if (layers.isEmpty()) {
            return layers;
        }
        int[] pixels = new int[source.length];
        int[] shades = new int[this.coverage.cardinality()];
        this.texture.forEachFrame(WHITE, (index, frame) -> {
            // 静态贴图计算调色板时已经读入唯一一帧。预计算调色板和动画仍需逐帧读取。
            if (prepared != null || this.texture.animation() != null) {
                readFrame(frame, source);
            }
            int cursor = 0;
            for (int i = this.coverage.nextSetBit(0); i >= 0; i = this.coverage.nextSetBit(i + 1)) {
                shades[cursor++] = palette.get(source[i] & 0xffffff);
            }
            for (Int2ObjectMap.Entry<Layer> entry : layers.int2ObjectEntrySet()) {
                int shade = entry.getIntKey();
                Layer layer = entry.getValue();
                cursor = 0;
                for (int i = this.coverage.nextSetBit(0); i >= 0; i = this.coverage.nextSetBit(i + 1)) {
                    pixels[i] = shades[cursor++] == shade ? source[i] : 0;
                    if (display != null && pixels[i] >>> 24 != 0) {
                        layer.include(i);
                    }
                }
                output.writeFrame(shade, index, pixels, layer);
            }
        });
        return layers;
    }

    private static void readFrame(BufferedImage frame, int[] source) {
        frame.getRGB(
                0,
                0,
                frame.getWidth(),
                frame.getHeight(),
                source,
                0,
                frame.getWidth()
        );
    }

    Int2IntMap palette(int maxLayers, int[] source) throws IOException {
        Int2LongOpenHashMap frequencies = new Int2LongOpenHashMap();
        // 只统计可染色面采样的非透明像素。动画共用一个调色板，插值帧也参与分组。
        this.texture.forEachFrame(WHITE, (index, frame) -> {
            readFrame(frame, source);
            for (int i = this.coverage.nextSetBit(0); i >= 0; i = this.coverage.nextSetBit(i + 1)) {
                if (source[i] >>> 24 != 0) {
                    frequencies.addTo(source[i] & 0xffffff, 1);
                }
            }
        });
        return DisplayDyePalette.group(frequencies, maxLayers);
    }

    record Output(String prefix, String directory, JsonObject textures, Path root) {
        void writeFrame(int shade, int index, int[] pixels, Layer layer) throws IOException {
            String name = this.prefix + "_" + Integer.toHexString(shade) + "_" + index;
            String path = this.directory + name;
            Path file = this.root.resolve(path + ".png");
            Files.createDirectories(file.getParent());
            int width = layer.crop == null ? layer.width : layer.crop.width;
            int height = layer.crop == null ? layer.height : layer.crop.height;
            try (OutputStream stream = Files.newOutputStream(file)) {
                PngOptimizer.writeArgb(stream, width, height, pixels);
            }
            this.textures.addProperty(name, path);
            layer.frames.add("Texture." + name);
        }
    }

    public static final class Layer {
        private final JsonArray frames = new JsonArray(1);
        private final int width;
        private final int height;
        private final int cell;
        private final int stride;
        private final int firstColumn;
        private final int firstRow;
        private final BitSet occupied;
        @Nullable
        private final Crop crop;

        Layer(int width, int height, boolean trackCoverage) {
            this(width, height, trackCoverage, null);
        }

        Layer(int width, int height, boolean trackCoverage, @Nullable Crop crop) {
            this.width = width;
            this.height = height;
            this.crop = crop;
            // 所有动画帧共用一份占用图。大纹理按格合并，最多 8 KiB，只会额外保留面。
            this.cell = Math.ceilDiv(Math.max(width, height), 256);
            this.firstColumn = crop == null ? 0 : crop.left / this.cell;
            this.firstRow = crop == null ? 0 : crop.top / this.cell;
            this.stride = Math.ceilDiv(crop == null ? width : crop.left + crop.width, this.cell) - this.firstColumn;
            int rows = Math.ceilDiv(crop == null ? height : crop.top + crop.height, this.cell) - this.firstRow;
            this.occupied = trackCoverage ? new BitSet(this.stride * rows) : null;
        }

        public JsonArray frames() {
            return this.frames;
        }

        void include(int pixel) {
            if (this.cell == 1) {
                this.occupied.set(pixel);
                return;
            }
            // 只保存裁剪区相交的格子，格线仍对齐原图，避免改变面剔除结果。
            int width = this.crop == null ? this.width : this.crop.width;
            int y = pixel / width;
            int x = pixel - y * width;
            if (this.crop != null) {
                x += this.crop.left;
                y += this.crop.top;
            }
            this.occupied.set((y / this.cell - this.firstRow) * this.stride + x / this.cell - this.firstColumn);
        }

        @Nullable
        Crop crop() {
            return this.crop;
        }

        JsonObject remap(JsonObject face) {
            if (this.crop == null) {
                return face;
            }
            JsonArray uv = face.getAsJsonArray("uv");
            JsonArray size = face.getAsJsonArray("uv_size");
            JsonObject mapped = new JsonObject();
            mapped.asMap().putAll(face.asMap());
            // 裁剪几何使用实际纹理尺寸，像素坐标只平移起点，保留反向 UV 的符号。
            float u = (float) (uv.get(0).getAsDouble() * this.width / 16 - this.crop.left);
            float v = (float) (uv.get(1).getAsDouble() * this.height / 16 - this.crop.top);
            mapped.add("uv", VectorUtils.toJson(u, v));
            mapped.add("uv_size", VectorUtils.toJson(size.get(0).getAsFloat() * this.width / 16, size.get(1).getAsFloat() * this.height / 16));
            return mapped;
        }

        boolean visible(JsonObject face) {
            Region region = Region.of(face, this.width, this.height);
            if (!region.inBounds) {
                return true;
            }
            // 四周各保留一像素供边缘采样，right 和 bottom 转为包含端点的格坐标。
            int left = Math.max(0, (region.left - 1) / this.cell - this.firstColumn);
            int top = Math.max(0, (region.top - 1) / this.cell - this.firstRow);
            int right = Math.min(this.stride - 1, region.right / this.cell - this.firstColumn);
            int bottom = region.bottom / this.cell - this.firstRow;
            if (left > right) {
                return false;
            }
            for (int row = top; row <= bottom; row++) {
                int next = this.occupied.nextSetBit(row * this.stride + left);
                if (next < 0) {
                    return false;
                }
                if (next <= row * this.stride + right) {
                    return true;
                }
                row = Math.max(row, next / this.stride - 1);
            }
            return false;
        }
    }
}
