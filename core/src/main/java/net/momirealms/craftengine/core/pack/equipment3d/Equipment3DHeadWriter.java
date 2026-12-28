package net.momirealms.craftengine.core.pack.equipment3d;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.ResourcePackUtils;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import static net.momirealms.craftengine.core.pack.equipment3d.Equipment3DModelJson.*;

final class Equipment3DHeadWriter {
    private static final String HEAD_SUFFIX = "_head_piece";
    private static final String[] AXES = {"x", "y", "z"};

    private Equipment3DHeadWriter() {
    }

    static boolean write(Path root, Equipment3DModel model, Equipment3DModel.Baked baked, Key itemId, Equipment3DTextures textures) throws IOException {
        if (baked.headCubes().isEmpty()) {
            return false;
        }
        if (baked.headRotatedAncestor()) {
            textures.warn("resource_pack.equipment3d.helmet.parent_rotation");
        }
        Map<Integer, String> references = new LinkedHashMap<>();
        JsonArray elements = new JsonArray(baked.headCubes().size());
        boolean requiresModernRotation = false;
        for (Equipment3DModel.Cube cube : baked.headCubes()) {
            JsonObject faces = faces(model, cube, textures, references);
            if (faces.isEmpty()) {
                continue;
            }
            if (stretched(cube)) {
                textures.warn("resource_pack.equipment3d.helmet.stretch", cube.name());
            }
            JsonObject element = new JsonObject();
            element.add("from", position(cube.from(), baked.headPivot(), -cube.inflate()));
            element.add("to", position(cube.to(), baked.headPivot(), cube.inflate()));
            element.add("faces", faces);
            if (Equipment3DModel.nonZero(cube.rotation())) {
                JsonObject rotation = rotation(cube, baked.headPivot());
                requiresModernRotation |= rotation.has("x");
                element.add("rotation", rotation);
            }
            elements.add(element);
        }
        if (elements.isEmpty()) {
            textures.warn("resource_pack.equipment3d.helmet.no_faces");
            return false;
        }
        if (requiresModernRotation) {
            textures.warn("resource_pack.equipment3d.helmet.rotation_version");
        }

        Key modelId = itemId.withSameNamespace("item/" + itemId.value());
        JsonObject head = new JsonObject();
        head.add("translation", vector(0, -6.4, 0));
        head.add("scale", vector(1.6, 1.6, 1.6));
        JsonObject itemModel = new JsonObject();
        itemModel.addProperty("parent", "minecraft:block/block");
        itemModel.add("textures", writeTextures(root, model, modelId, textures, references));
        itemModel.add("elements", elements);
        itemModel.add("display", GsonHelper.createObject("head", head));
        ResourcePackUtils.writeJson(itemModel, root.resolve(ResourcePackUtils.modelPath(modelId)));
        JsonObject definition = new JsonObject();
        definition.addProperty("type", "minecraft:model");
        definition.addProperty("model", modelId.asString());
        ResourcePackUtils.writeJson(GsonHelper.createObject("model", definition), root.resolve(ResourcePackUtils.itemDefinitionPath(itemId)));
        return true;
    }

    private static JsonObject faces(Equipment3DModel model, Equipment3DModel.Cube cube, Equipment3DTextures textures, Map<Integer, String> references) {
        JsonObject faces = new JsonObject();
        for (Map.Entry<String, Equipment3DModel.FaceDef> entry : cube.faces().entrySet()) {
            Equipment3DModel.FaceDef face = entry.getValue();
            int index = face.texture();
            if (textures.image(index) == null) {
                continue;
            }
            String textureRef = references.computeIfAbsent(index, ignored -> Integer.toString(references.size()));
            Equipment3DModel.Texture texture = model.textures().get(index);
            JsonObject data = new JsonObject();
            data.add("uv", uv(face.uv(), 16d / Math.max(1, texture.uvWidth()), 16d / Math.max(1, texture.uvHeight()), 0));
            data.addProperty("texture", "#" + textureRef);
            int angle = Math.floorMod(face.rotation(), 360);
            if (angle != 0) {
                data.addProperty("rotation", angle);
            }
            faces.add(entry.getKey(), data);
        }
        return faces;
    }

    private static JsonObject writeTextures(Path root, Equipment3DModel model, Key modelId, Equipment3DTextures textures, Map<Integer, String> references) throws IOException {
        String name = modelId.value();
        String base = name.endsWith(HEAD_SUFFIX) ? name.substring(0, name.length() - HEAD_SUFFIX.length()) : name;
        JsonObject result = new JsonObject();
        for (Map.Entry<Integer, String> entry : references.entrySet()) {
            int index = entry.getKey();
            Key textureId = modelId.withSameNamespace(base + "_head_" + entry.getValue());
            Path file = root.resolve(ResourcePackUtils.texturePath(textureId));
            textures.image(index).write(file);
            JsonObject metadata = model.textures().get(index).mcmeta();
            if (metadata != null) {
                GsonHelper.writeGeneratedJsonFile(metadata, file.resolveSibling(file.getFileName() + ".mcmeta"));
            }
            result.addProperty(entry.getValue(), textureId.asString());
        }
        result.add("particle", result.get("0"));
        return result;
    }

    private static JsonArray position(double[] point, double[] pivot, double inflate) {
        // 将头部旋转中心对齐到物品模型的 (8, 8, 8)，两端的膨胀量符号相反
        double offset = 8 + inflate;
        return vector(point[0] - pivot[0] + offset, point[1] - pivot[1] + offset, point[2] - pivot[2] + offset);
    }

    private static JsonObject rotation(Equipment3DModel.Cube cube, double[] pivot) {
        JsonObject rotation = new JsonObject();
        rotation.add("origin", position(cube.origin(), pivot, 0));
        double[] angles = cube.rotation();
        int axis = -1;
        for (int i = 0; i < 3; i++) {
            if (Math.abs(angles[i]) <= 1e-9) {
                continue;
            }
            // 多轴旋转或单轴超过 45 度时，使用 1.21.11 起支持的三轴格式
            if (axis >= 0 || Math.abs(angles[i]) > 45) {
                for (int j = 0; j < 3; j++) {
                    rotation.addProperty(AXES[j], rounded(angles[j]));
                }
                return rotation;
            }
            axis = i;
        }
        rotation.addProperty("axis", AXES[axis]);
        rotation.addProperty("angle", rounded(angles[axis]));
        return rotation;
    }
}
