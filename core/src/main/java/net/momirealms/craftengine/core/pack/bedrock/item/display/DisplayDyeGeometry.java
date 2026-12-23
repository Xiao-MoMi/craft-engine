package net.momirealms.craftengine.core.pack.bedrock.item.display;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

final class DisplayDyeGeometry {
    private DisplayDyeGeometry() {
    }

    static JsonArray filter(JsonArray bones, DisplayDyeMasks.Layer mask) {
        JsonArray result = bones;
        boolean visible = false;
        for (int i = 0; i < bones.size(); i++) {
            JsonObject bone = bones.get(i).getAsJsonObject();
            JsonArray cubes = bone.getAsJsonArray("cubes");
            if (cubes == null) {
                continue;
            }
            JsonArray filtered = filterCubes(cubes, mask);
            visible |= !filtered.isEmpty();
            if (filtered == cubes) {
                continue;
            }
            if (result == bones) {
                result = new JsonArray(bones.size());
                result.addAll(bones);
            }
            JsonObject copy = new JsonObject();
            copy.asMap().putAll(bone.asMap());
            if (filtered.isEmpty()) {
                copy.remove("cubes");
            } else {
                copy.add("cubes", filtered);
            }
            result.set(i, copy);
        }
        return visible || bones.isEmpty() ? result : new JsonArray();
    }

    private static JsonArray filterCubes(JsonArray cubes, DisplayDyeMasks.Layer mask) {
        JsonArray result = cubes;
        for (int i = 0; i < cubes.size(); i++) {
            JsonObject cube = cubes.get(i).getAsJsonObject();
            JsonObject filtered = filterCube(cube, mask);
            if (result == cubes) {
                if (filtered == cube) {
                    continue;
                }
                result = new JsonArray(i);
                for (int j = 0; j < i; j++) {
                    result.add(cubes.get(j));
                }
            }
            if (filtered != null) {
                result.add(filtered);
            }
        }
        return result;
    }

    @Nullable
    private static JsonObject filterCube(JsonObject cube, DisplayDyeMasks.Layer mask) {
        JsonObject faces = cube.getAsJsonObject("uv");
        // 按原顺序记录六个面的可见位。裁剪后即使全部可见也需要重建 UV 表。
        int visible = 0;
        int bit = 1;
        for (Map.Entry<String, JsonElement> face : faces.entrySet()) {
            if (mask.visible(face.getValue().getAsJsonObject())) {
                visible |= bit;
            }
            bit <<= 1;
        }
        if (visible == 0) {
            return null;
        }
        if (visible == bit - 1 && mask.crop() == null) {
            return cube;
        }
        JsonObject filtered = new JsonObject();
        bit = 1;
        for (Map.Entry<String, JsonElement> face : faces.entrySet()) {
            if ((visible & bit) != 0) {
                filtered.add(face.getKey(), mask.remap(face.getValue().getAsJsonObject()));
            }
            bit <<= 1;
        }
        JsonObject copy = new JsonObject();
        copy.asMap().putAll(cube.asMap());
        copy.add("uv", filtered);
        return copy;
    }
}
