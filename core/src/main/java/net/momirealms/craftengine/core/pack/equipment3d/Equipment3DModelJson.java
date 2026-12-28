package net.momirealms.craftengine.core.pack.equipment3d;

import com.google.gson.JsonArray;

public final class Equipment3DModelJson {

    private Equipment3DModelJson() {
    }

    public static double rounded(double value) {
        return Math.round(value * 10000) / 10000d;
    }

    public static JsonArray vector(double... values) {
        JsonArray array = new JsonArray(values.length);
        for (double value : values) {
            array.add(rounded(value));
        }
        return array;
    }

    static JsonArray uv(double[] uv, double scaleX, double scaleY, int offsetY) {
        return vector(uv[0] * scaleX, uv[1] * scaleY + offsetY, uv[2] * scaleX, uv[3] * scaleY + offsetY);
    }

    static boolean stretched(Equipment3DModel.Cube cube) {
        for (double value : cube.stretch()) {
            if (Math.abs(value - 1) > 1e-9) {
                return true;
            }
        }
        return false;
    }
}
