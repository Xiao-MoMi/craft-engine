package net.momirealms.craftengine.core.pack.bedrock.item.display;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectRBTreeMap;
import net.momirealms.craftengine.core.pack.bedrock.texture.TextureData;
import net.momirealms.craftengine.core.util.ImageUtils;
import net.momirealms.craftengine.core.util.VectorUtils;
import org.jetbrains.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.nio.file.Path;
import java.util.BitSet;

import static net.momirealms.craftengine.core.pack.bedrock.texture.JavaPackTextureSource.WHITE;

public record DisplayDyeMasks(TextureData texture, BitSet coverage) {

    record MaskKey(DisplayDyeMasks source, int maxLayers, @Nullable Crop crop) {
    }

    static MaskKey displayKey(TextureData texture, JsonArray bones, int maxLayers, @Nullable DisplayDyeMasks prepared) {
        int width = texture.image().getWidth();
        int height = texture.image().getHeight();
        BitSet coverage = prepared == null ? new BitSet(width * height) : prepared.coverage;
        int left = width;
        int top = height;
        int right = 0;
        int bottom = 0;
        boolean canCrop = texture.animation() == null;
        for (JsonElement bone : bones) {
            JsonArray cubes = bone.getAsJsonObject().getAsJsonArray("cubes");
            if (cubes == null) {
                continue;
            }
            for (JsonElement cube : cubes) {
                for (JsonElement value : cube.getAsJsonObject().getAsJsonObject("uv").asMap().values()) {
                    Region region = Region.of(value.getAsJsonObject(), width, height);
                    if (prepared == null) {
                        region.cover(coverage, width);
                    }
                    if (canCrop) {
                        canCrop = region.inBounds;
                        left = Math.min(left, region.left);
                        top = Math.min(top, region.top);
                        right = Math.max(right, region.right);
                        bottom = Math.max(bottom, region.bottom);
                    }
                }
            }
        }
        // 所有色阶共用同一组 UV，裁剪边界多留一个采样像素。越界 UV 可能与合法 UV 具有相同的 coverage。
        Crop window = null;
        if (canCrop && !coverage.isEmpty()) {
            left = Math.max(0, left - 1);
            top = Math.max(0, top - 1);
            right = Math.min(width, right + 1);
            bottom = Math.min(height, bottom + 1);
            if (left > 0 || top > 0 || right < width || bottom < height) {
                window = new Crop(left, top, right - left, bottom - top);
            }
        }
        DisplayDyeMasks source = prepared == null ? new DisplayDyeMasks(texture, coverage) : prepared;
        return new MaskKey(source, maxLayers, window);
    }

    static boolean cover(BitSet coverage, JsonObject face, int width, int height) {
        Region region = Region.of(face, width, height);
        region.cover(coverage, width);
        return region.inBounds;
    }

    private record Region(int left, int top, int right, int bottom, boolean inBounds) {
        private void cover(BitSet coverage, int width) {
            for (int y = this.top; y < this.bottom; y++) {
                coverage.set(y * width + this.left, y * width + this.right);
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
        private DisplayDyeMasks apply(DisplayDyeMasks source) {
            BufferedImage image = source.texture.image();
            int stride = image.getWidth();
            BitSet local;
            if (this.width == stride) {
                local = source.coverage.get(this.top * stride, (this.top + this.height) * stride);
            } else {
                // 横向有裁剪时每行至少有一个未覆盖的边缘，连续像素段不会跨行。
                local = new BitSet(this.width * this.height);
                for (int start = source.coverage.nextSetBit(0); start >= 0; ) {
                    int end = source.coverage.nextClearBit(start);
                    int row = start / stride;
                    int offset = (row - this.top) * this.width - row * stride - this.left;
                    local.set(start + offset, end + offset);
                    start = source.coverage.nextSetBit(end);
                }
            }
            return new DisplayDyeMasks(new TextureData(image.getSubimage(this.left, this.top, this.width, this.height), null), local);
        }
    }

    private static int firstPixel(double start, double end, int size) {
        return Math.clamp((int) Math.floor(Math.min(start, end) * size / 16), 0, size - 1);
    }

    private static int endPixel(double start, double end, int size, int first) {
        return Math.clamp((int) Math.ceil(Math.max(start, end) * size / 16), first + 1, size);
    }

    public Int2ObjectMap<Layer> write(String prefix, String directory, JsonObject textures, Path root, int maxLayers) throws IOException {
        return this.writeLayers(
                prefix,
                directory,
                textures,
                root,
                maxLayers,
                null,
                false,
                null
        );
    }

    Int2ObjectMap<Layer> writeLayers(
            String prefix,
            String directory,
            JsonObject textures,
            Path root,
            int maxLayers,
            @Nullable Int2IntMap prepared,
            boolean trackCoverage,
            @Nullable Crop crop
    ) throws IOException {
        DisplayDyeMasks output = crop == null ? this : crop.apply(this);
        int width = output.texture.image().getWidth();
        int height = output.texture.image().getHeight();
        int[] source = new int[width * height];
        Int2IntMap palette = prepared == null ? output.palette(maxLayers, source) : prepared;
        Int2ObjectMap<Layer> layers = new Int2ObjectRBTreeMap<>();
        for (int shade : palette.values()) {
            if (!layers.containsKey(shade)) {
                layers.put(shade, new Layer(this.texture.image().getWidth(), this.texture.image().getHeight(), trackCoverage, crop));
            }
        }
        if (layers.isEmpty()) {
            return layers;
        }
        BufferedImage mask = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        int[] pixels = ((DataBufferInt) mask.getRaster().getDataBuffer()).getData();
        int[] shades = new int[source.length];
        output.texture.forEachFrame(WHITE, (index, frame) -> {
            frame.getRGB(0, 0, width, height, source, 0, width);
            for (int i = output.coverage.nextSetBit(0); i >= 0; i = output.coverage.nextSetBit(i + 1)) {
                shades[i] = palette.get(source[i] & 0xffffff);
            }
            for (Int2ObjectMap.Entry<Layer> entry : layers.int2ObjectEntrySet()) {
                int shade = entry.getIntKey();
                Layer layer = entry.getValue();
                for (int i = output.coverage.nextSetBit(0); i >= 0; i = output.coverage.nextSetBit(i + 1)) {
                    pixels[i] = shades[i] == shade ? source[i] : 0;
                    if (trackCoverage && pixels[i] >>> 24 != 0) {
                        layer.include(i);
                    }
                }
                writeFrame(
                        prefix,
                        directory,
                        textures,
                        root,
                        shade,
                        index,
                        mask,
                        layer.frames()
                );
            }
        });
        return layers;
    }

    Int2IntMap palette(int maxLayers, int[] source) throws IOException {
        int width = this.texture.image().getWidth();
        int height = this.texture.image().getHeight();
        Int2LongOpenHashMap frequencies = new Int2LongOpenHashMap();
        // 只统计可染色面采样的非透明像素。动画共用一个调色板，插值帧也参与分组。
        this.texture.forEachFrame(WHITE, (index, frame) -> {
            frame.getRGB(0, 0, width, height, source, 0, width);
            for (int i = this.coverage.nextSetBit(0); i >= 0; i = this.coverage.nextSetBit(i + 1)) {
                if (source[i] >>> 24 != 0) {
                    frequencies.addTo(source[i] & 0xffffff, 1);
                }
            }
        });
        return DisplayDyePalette.group(frequencies, maxLayers);
    }

    static void writeFrame(
            String prefix,
            String directory,
            JsonObject textures,
            Path root,
            int shade,
            int index,
            BufferedImage mask,
            JsonArray frames
    ) throws IOException {
        String name = prefix + "_" + Integer.toHexString(shade) + "_" + index;
        String path = directory + name;
        ImageUtils.writePng(mask, root.resolve(path + ".png"));
        textures.addProperty(name, path);
        frames.add("Texture." + name);
    }

    public static final class Layer {
        private final JsonArray frames = new JsonArray(1);
        private final int width;
        private final int height;
        private final int cell;
        private final int stride;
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
            this.stride = Math.ceilDiv(width, this.cell);
            this.occupied = trackCoverage ? new BitSet(this.stride * Math.ceilDiv(height, this.cell)) : null;
        }

        public JsonArray frames() {
            return this.frames;
        }

        void include(int pixel) {
            // 面剔除始终在原图坐标系内完成，避免 UV 重映射后的舍入误差改变边缘可见性。
            if (this.crop != null) {
                pixel = (pixel / this.crop.width + this.crop.top) * this.width + pixel % this.crop.width + this.crop.left;
            }
            if (this.cell == 1) {
                this.occupied.set(pixel);
            } else {
                int row = pixel / this.width;
                this.occupied.set(row / this.cell * this.stride + (pixel - row * this.width) / this.cell);
            }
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
            int left = Math.max(0, region.left - 1) / this.cell;
            int top = Math.max(0, region.top - 1) / this.cell;
            int right = Math.min(this.width - 1, region.right) / this.cell;
            int bottom = Math.min(this.height - 1, region.bottom) / this.cell;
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
