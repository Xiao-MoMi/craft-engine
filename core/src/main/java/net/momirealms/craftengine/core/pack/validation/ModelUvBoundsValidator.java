package net.momirealms.craftengine.core.pack.validation;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.momirealms.craftengine.core.pack.model.ModelJsonKeys;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.ModelUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class ModelUvBoundsValidator {
    private static final float MIN_UV = 0f;
    private static final float MAX_UV = 16f;

    private ModelUvBoundsValidator() {
    }

    public static List<Problem> validate(JsonObject model, Map<String, Key> textures) {
        if (!(model.get(ModelJsonKeys.ELEMENTS) instanceof JsonArray elements) || elements.isEmpty()) {
            return List.of();
        }

        List<Problem> problems = null;
        float[] from = new float[3];
        float[] to = new float[3];
        float[] explicitUv = new float[4];
        for (int elementIndex = 0; elementIndex < elements.size(); elementIndex++) {
            if (!(elements.get(elementIndex) instanceof JsonObject element)) {
                continue;
            }

            if (!(element.get(ModelJsonKeys.FACES) instanceof JsonObject faces) || !readFiniteFloats(element.get(ModelJsonKeys.FROM), from) || !readFiniteFloats(element.get(ModelJsonKeys.TO), to)) {
                continue;
            }

            for (Map.Entry<String, JsonElement> entry : faces.entrySet()) {
                if (!(entry.getValue() instanceof JsonObject face) || !isRenderable(entry.getKey(), from, to)) {
                    continue;
                }

                JsonElement coordinates = face.get(ModelJsonKeys.UV);
                float[] uv;
                if (coordinates == null) {
                    uv = ModelUtils.defaultUv(entry.getKey(), from, to);
                } else {
                    if (!readFiniteFloats(coordinates, explicitUv)) {
                        continue;
                    }
                    uv = explicitUv;
                }
                if (uv == null || !isOutOfBounds(uv)) {
                    continue;
                }

                if (problems == null) {
                    problems = new ArrayList<>();
                }
                problems.add(new Problem(
                        elementIndex,
                        entry.getKey(),
                        resolveTexture(face, textures),
                        uv[0], uv[1], uv[2], uv[3]
                ));
            }
        }
        return problems == null ? List.of() : problems;
    }

    public static int fix(JsonObject model, List<Problem> problems) {
        if (!(model.get(ModelJsonKeys.ELEMENTS) instanceof JsonArray elements)) {
            return 0;
        }

        int fixed = 0;
        for (Problem problem : problems) {
            if (problem.elementIndex() < 0 || problem.elementIndex() >= elements.size()
                    || !(elements.get(problem.elementIndex()) instanceof JsonObject element)
                    || !(element.get(ModelJsonKeys.FACES) instanceof JsonObject faces)
                    || !(faces.get(problem.face()) instanceof JsonObject face)) {
                continue;
            }

            JsonArray uv = new JsonArray();
            uv.add(clamp(problem.u1()));
            uv.add(clamp(problem.v1()));
            uv.add(clamp(problem.u2()));
            uv.add(clamp(problem.v2()));
            face.add(ModelJsonKeys.UV, uv);
            fixed++;
        }
        return fixed;
    }

    private static boolean readFiniteFloats(JsonElement coordinates, float[] values) {
        if (!(coordinates instanceof JsonArray array) || array.size() != values.length) {
            return false;
        }
        try {
            for (int i = 0; i < values.length; i++) {
                float value = array.get(i).getAsFloat();
                if (!Float.isFinite(value)) {
                    return false;
                }
                values[i] = value;
            }
        } catch (RuntimeException ignored) {
            return false;
        }
        return true;
    }

    private static boolean isRenderable(String face, float[] from, float[] to) {
        return switch (face) {
            case "down", "up" -> from[0] != to[0] && from[2] != to[2];
            case "north", "south" -> from[0] != to[0] && from[1] != to[1];
            case "west", "east" -> from[1] != to[1] && from[2] != to[2];
            default -> false;
        };
    }

    private static boolean isOutOfBounds(float[] uv) {
        float minU = Math.min(uv[0], uv[2]);
        float minV = Math.min(uv[1], uv[3]);
        float maxU = Math.max(uv[0], uv[2]);
        float maxV = Math.max(uv[1], uv[3]);
        return minU < MIN_UV || minV < MIN_UV || maxU > MAX_UV || maxV > MAX_UV;
    }

    private static float clamp(float value) {
        return Math.clamp(value, MIN_UV, MAX_UV);
    }

    private static String resolveTexture(JsonObject face, Map<String, Key> textures) {
        if (!(face.get(ModelJsonKeys.TEXTURE) instanceof JsonPrimitive texturePrimitive)) {
            return "<missing>";
        }

        String texture = texturePrimitive.getAsString();
        if (!texture.startsWith("#")) {
            return texture;
        }

        Key resolved = textures.get(texture.substring(1));
        return resolved == null ? texture : resolved.asString();
    }

    public record Problem(int elementIndex,
                          String face,
                          String texture,
                          float u1, float v1,
                          float u2, float v2) {

        public String uv() {
            return "[" + u1 + ", " + v1 + ", " + u2 + ", " + v2 + "]";
        }
    }
}
