package net.momirealms.craftengine.core.pack.bedrock.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.momirealms.craftengine.core.pack.bedrock.model.BedrockGeneratedGeometry.EdgeMerging;
import net.momirealms.craftengine.core.pack.bedrock.model.BedrockGeneratedGeometry.Outline;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;

public final class BedrockGeneratedLayerCache {
    private static final String[] FACES = {"south", "north", "up", "down", "west", "east"};
    private final LinkedHashMap<Key, Template> layers = new LinkedHashMap<>(16, 0.75f, true);
    private final int maxBytes;
    private long retainedBytes;

    public BedrockGeneratedLayerCache() {
        this(4 * 1024 * 1024);
    }

    BedrockGeneratedLayerCache(int maxBytes) {
        this.maxBytes = maxBytes;
    }

    public void addLayer(JsonArray cubes, Outline outline, @Nullable String material, int layer, int textureWidth, int textureHeight, EdgeMerging merging) {
        Key key = new Key(outline, material, layer, textureWidth, textureHeight, merging);
        Template template = this.layers.get(key);
        if (template != null) {
            template.appendTo(cubes);
            return;
        }
        int start = cubes.size();
        BedrockGeneratedGeometry.addLayer(cubes, outline, material, layer, textureWidth, textureHeight, merging);
        template = Template.capture(cubes, start, material, this.maxBytes);
        if (template == null) {
            return;
        }
        while (this.retainedBytes + template.weight > this.maxBytes) {
            this.retainedBytes -= this.layers.pollFirstEntry().getValue().weight;
        }
        this.layers.put(key, template);
        this.retainedBytes += template.weight;
    }

    private record Key(Outline outline, @Nullable String material, int layer, int textureWidth, int textureHeight, EdgeMerging merging) {
    }

    private record Template(byte[] faceMasks, JsonPrimitive[] coordinates, @Nullable JsonPrimitive material, long weight) {

        @Nullable
        private static Template capture(JsonArray cubes, int start, @Nullable String material, int maxBytes) {
            int count = cubes.size() - start;
            // 坐标表按 8 字节引用计费，另计数组、缓存条目和材质名。
            long baseBytes = 256L + count + (material == null ? 0L : 2L * material.length());
            long coordinateCount = 6L * count;
            for (int i = start; i < cubes.size(); i++) {
                coordinateCount += 4L * cubes.get(i).getAsJsonObject().getAsJsonObject("uv").size();
                if (baseBytes + coordinateCount * 8 > maxBytes) {
                    return null;
                }
            }
            long arrayBytes = baseBytes + coordinateCount * 8;
            long weight = arrayBytes;
            byte[] faceMasks = new byte[count];
            JsonPrimitive[] coordinates = new JsonPrimitive[(int) coordinateCount];
            Int2ObjectOpenHashMap<JsonPrimitive> numbers = new Int2ObjectOpenHashMap<>();
            int offset = 0;
            for (int i = 0; i < count; i++) {
                JsonObject cube = cubes.get(start + i).getAsJsonObject();
                offset = captureVector(cube.getAsJsonArray("origin"), coordinates, offset, numbers);
                offset = captureVector(cube.getAsJsonArray("size"), coordinates, offset, numbers);
                JsonObject uv = cube.getAsJsonObject("uv");
                for (int side = 0; side < FACES.length; side++) {
                    JsonObject face = uv.getAsJsonObject(FACES[side]);
                    if (face != null) {
                        faceMasks[i] |= (byte) (1 << side);
                        offset = captureVector(face.getAsJsonArray("uv"), coordinates, offset, numbers);
                        offset = captureVector(face.getAsJsonArray("uv_size"), coordinates, offset, numbers);
                    }
                }
                weight = arrayBytes + 48L * numbers.size();
                if (weight > maxBytes) {
                    return null;
                }
            }
            return new Template(faceMasks, coordinates, material == null ? null : new JsonPrimitive(material), weight);
        }

        private static int captureVector(JsonArray vector, JsonPrimitive[] coordinates, int offset, Int2ObjectOpenHashMap<JsonPrimitive> numbers) {
            for (int i = 0; i < vector.size(); i++) {
                JsonPrimitive number = vector.get(i).getAsJsonPrimitive();
                JsonPrimitive existing = numbers.putIfAbsent(Float.floatToRawIntBits(number.getAsFloat()), number);
                coordinates[offset++] = existing == null ? number : existing;
            }
            return offset;
        }

        private void appendTo(JsonArray cubes) {
            int offset = 0;
            for (int mask : this.faceMasks) {
                // 只共享不可变的数值。后续缩放、染色和拆层可以就地修改每个外观自己的容器。
                JsonObject cube = new JsonObject();
                cube.add("origin", this.vector(offset, 3));
                cube.add("size", this.vector(offset + 3, 3));
                offset += 6;
                JsonObject faces = new JsonObject();
                while (mask != 0) {
                    int side = Integer.numberOfTrailingZeros(mask);
                    mask &= mask - 1;
                    JsonObject face = new JsonObject();
                    face.add("uv", this.vector(offset, 2));
                    face.add("uv_size", this.vector(offset + 2, 2));
                    offset += 4;
                    if (this.material != null) {
                        face.add("material_instance", this.material);
                    }
                    faces.add(FACES[side], face);
                }
                cube.add("uv", faces);
                cubes.add(cube);
            }
        }

        private JsonArray vector(int offset, int size) {
            JsonArray vector = new JsonArray(size);
            for (int i = 0; i < size; i++) {
                vector.add(this.coordinates[offset + i]);
            }
            return vector;
        }
    }
}
