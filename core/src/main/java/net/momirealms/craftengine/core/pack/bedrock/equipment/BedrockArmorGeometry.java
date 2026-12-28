package net.momirealms.craftengine.core.pack.bedrock.equipment;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import net.momirealms.craftengine.core.entity.EquipmentSlot;
import net.momirealms.craftengine.core.pack.bedrock.model.BedrockElementGeometry;
import net.momirealms.craftengine.core.pack.bedrock.model.BedrockModelTransform;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DModel;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DModel.Cube;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DModel.FaceDef;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DModel.Group;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DModel.Node;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DModel.Transform;
import net.momirealms.craftengine.core.util.GsonHelper;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Matrix4d;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static net.momirealms.craftengine.core.pack.equipment3d.Equipment3DModel.nonZero;
import static net.momirealms.craftengine.core.pack.equipment3d.Equipment3DModelJson.rounded;
import static net.momirealms.craftengine.core.pack.equipment3d.Equipment3DModelJson.vector;

final class BedrockArmorGeometry {
    private static final int RIGHT_FOOT = 6;
    private static final int LEFT_FOOT = 7;
    private static final Map<String, Map<EquipmentSlot, List<Bone>>> RIGS = GsonHelper.get().fromJson(
            GsonHelper.readJsonFromResource("/bedrock/equipment/rigs.json"),
            new TypeToken<Map<String, Map<EquipmentSlot, List<Bone>>>>() {}.getType()
    );
    private final Map<EquipmentSlot, List<Bone>> rig;
    private final boolean wings;
    private final List<BedrockArmorAtlas> atlases;
    private final int[] textureLayers;
    private final JsonObject[] faces;
    private final int[] usedLayers = new int[6];
    private final Part[] parts = new Part[9];
    private boolean reversedFeet;

    BedrockArmorGeometry(Equipment3DModel model, List<BedrockArmorAtlas> atlases) {
        this.rig = RIGS.get(model.type());
        this.wings = model.type().equals("wings");
        this.atlases = atlases;
        this.textureLayers = BedrockArmorAtlas.layers(atlases, model.textures().size());
        this.faces = new JsonObject[atlases.size()];
        this.bindParts(model);
        this.collect(model.outliner(), -1, Transform.IDENTITY, null);
        for (Part part : this.parts) {
            if (part != null && part.bounds != null && part.radius > 0) {
                part.attach();
            }
        }
    }

    private void bindParts(Equipment3DModel model) {
        boolean baby = model.type().equals("humanoid_baby");
        double[] right = model.pivots().get(RIGHT_FOOT);
        double[] left = model.pivots().get(LEFT_FOOT);
        // 原版幼体模板把 right_foot 放在 left_leg 下。手工校正过的模板保留自己的侧别。
        this.reversedFeet = baby && right != null && left != null && right[0] < 0 && left[0] > 0;
        Bounds[] inferred = new Bounds[this.parts.length];
        for (List<Bone> bones : this.rig.values()) {
            for (Bone bone : bones) {
                if (bone.part == null) {
                    continue;
                }
                int source = this.mappedPart(bone.part);
                int pivotPart = bone.pivotPart == null ? source : bone.pivotPart;
                double[] pivot = model.pivots().get(pivotPart);
                if (pivot != null) {
                    this.parts[bone.part] = new Part(bone, this.atlases.size(), pivot, 16);
                } else if (!this.wings && source == 1) {
                    this.parts[bone.part] = new Part(bone, this.atlases.size(), baby ? new double[]{0, 9, 0} : model.headPivot(), 1);
                } else {
                    if (inferred[pivotPart] == null) {
                        inferred[pivotPart] = new Bounds();
                    }
                    this.parts[bone.part] = new Part(bone, this.atlases.size(), inferred[pivotPart]);
                }
            }
        }
    }

    private int mappedPart(int part) {
        if (!this.reversedFeet) {
            return part;
        }
        return switch (part) {
            case RIGHT_FOOT -> LEFT_FOOT;
            case LEFT_FOOT -> RIGHT_FOOT;
            default -> part;
        };
    }

    Set<EquipmentSlot> slots() {
        return this.rig.keySet();
    }

    private void collect(List<Node> nodes, int part, Transform transform, @Nullable Matrix4d pose) {
        for (Node node : nodes) {
            if (node instanceof Group group) {
                Matrix4d child = pose;
                if (!group.restPose() && nonZero(group.rotation())) {
                    double[] origin = group.origin();
                    double[] rotation = group.rotation();
                    child = pose == null ? new Matrix4d() : new Matrix4d(pose);
                    child.translate(-origin[0], origin[1], origin[2])
                            .rotateZYX(-Math.toRadians(rotation[2]), -Math.toRadians(rotation[1]), Math.toRadians(rotation[0]))
                            .translate(origin[0], -origin[1], -origin[2]);
                }
                this.collect(group.children(), group.part() < 0 ? part : this.mappedPart(group.part()), group.transform(), child);
            } else if (node instanceof Cube cube) {
                if (part >= 0 && part < this.parts.length && this.parts[part] != null) {
                    this.addCube(this.parts[part], cube, transform, pose);
                }
            }
        }
    }

    private void addCube(Part part, Cube cube, Transform transform, @Nullable Matrix4d pose) {
        if (cube.faces().isEmpty()) {
            return;
        }
        Vector3f size = new Vector3f();
        for (int i = 0; i < 3; i++) {
            double extent = (cube.to()[i] - cube.from()[i] + 2 * cube.inflate()) * cube.stretch()[i];
            size.setComponent(i, (float) rounded(extent / transform.scale()[i]));
        }
        // Reflect X before composing the group and cube rotations in Bedrock coordinates.
        double[] center = cube.origin();
        Vector3d pivot = new Vector3d(-center[0], center[1], center[2]);
        if (pose != null) {
            pose.transformPosition(pivot);
        }
        Vector3f origin = new Vector3f();
        for (int i = 0; i < 3; i++) {
            double sign = i == 0 ? -1 : 1;
            double local = (cube.from()[i] + cube.to()[i]) / 2 - center[i];
            double position = (pivot.get(i) - sign * transform.offset()[i]) / transform.scale()[i];
            pivot.setComponent(i, rounded(position));
            origin.setComponent(i, (float) rounded(position + sign * local / transform.scale()[i] - size.get(i) / 2));
        }
        Matrix3d matrix = null;
        double[] angles = cube.rotation();
        if (pose != null || nonZero(angles)) {
            matrix = pose == null ? new Matrix3d() : new Matrix3d(pose);
            matrix.rotateZYX(-Math.toRadians(angles[2]), -Math.toRadians(angles[1]), Math.toRadians(angles[0]));
        }
        if (part.bounds != null) {
            part.bounds.add(cube, origin, size, pivot, matrix);
        }
        int count = 0;
        for (Map.Entry<String, FaceDef> entry : cube.faces().entrySet()) {
            String direction = entry.getKey();
            boolean visible = switch (direction) {
                case "north", "south" -> size.x != 0 && size.y != 0;
                case "east", "west" -> size.z != 0 && size.y != 0;
                case "up", "down" -> size.x != 0 && size.z != 0;
                default -> false;
            };
            FaceDef face = entry.getValue();
            int layer = this.textureLayers[face.texture()];
            if (!visible || layer < 0) {
                continue;
            }
            if (this.faces[layer] == null) {
                this.usedLayers[count++] = layer;
                this.faces[layer] = new JsonObject();
            }
            this.faces[layer].add(direction, this.atlases.get(layer).face(direction, face));
        }
        if (count == 0) {
            return;
        }
        Vector3f rotation = null;
        Vector3f centerOfRotation = null;
        if (matrix != null) {
            rotation = BedrockModelTransform.rotationAngles(matrix);
            rotation.set((float) rounded(rotation.x), (float) rounded(rotation.y), (float) rounded(rotation.z));
            centerOfRotation = new Vector3f(pivot.add(part.offset));
        }
        origin.add((float) part.offset.x, (float) part.offset.y, (float) part.offset.z);
        part.include(origin, size, centerOfRotation);
        for (int i = 0; i < count; i++) {
            int layer = this.usedLayers[i];
            if (part.cubes[layer] == null) {
                part.cubes[layer] = new JsonArray();
            }
            BedrockElementGeometry.addCube(
                    part.cubes[layer],
                    origin,
                    size,
                    this.faces[layer],
                    centerOfRotation,
                    rotation
            );
            this.faces[layer] = null;
        }
    }

    @Nullable
    JsonObject write(EquipmentSlot slot, int layer, String identifier) {
        List<Bone> skeleton = this.rig.get(slot);
        double radius = 0;
        for (Bone bone : skeleton) {
            if (bone.part != null && this.parts[bone.part].cubes[layer] != null) {
                radius = Math.max(radius, this.parts[bone.part].radius);
            }
        }
        if (radius == 0) {
            return null;
        }
        JsonArray bones = new JsonArray(skeleton.size());
        for (Bone bone : skeleton) {
            JsonObject node = new JsonObject();
            node.addProperty("name", bone.name);
            if (bone.parent != null) {
                node.addProperty("parent", bone.parent);
            }
            node.add("pivot", vector(bone.pivot));
            if (bone.part != null) {
                JsonArray geometry = this.parts[bone.part].cubes[layer];
                if (geometry != null) {
                    node.add("cubes", geometry);
                }
            }
            bones.add(node);
        }
        BedrockArmorAtlas atlas = this.atlases.get(layer);
        radius = Math.max(16, radius);
        if (this.wings) {
            radius = (radius + 8) * 1.067;
        }
        JsonObject description = new JsonObject();
        description.addProperty("identifier", identifier);
        description.addProperty("texture_width", atlas.width());
        description.addProperty("texture_height", atlas.height());
        description.addProperty("visible_bounds_width", Math.ceil(radius / 8));
        description.addProperty("visible_bounds_height", Math.ceil(radius / 8));
        description.add("visible_bounds_offset", vector(0, 1, 0));
        JsonObject result = new JsonObject();
        result.add("description", description);
        result.add("bones", bones);
        return result;
    }

    private record Bone(
            String name,
            @Nullable String parent,
            double[] pivot,
            @Nullable Integer part,
            @Nullable Integer pivotPart,
            @Nullable double[] anchor
    ) {
    }

    private static final class Part {
        private final Bone bone;
        private final JsonArray[] cubes;
        private final Vector3d offset = new Vector3d();
        private final Bounds bounds;
        private double radius;

        private Part(Bone bone, int layers, @Nullable Bounds bounds) {
            this.bone = bone;
            this.cubes = new JsonArray[layers];
            this.bounds = bounds;
        }

        private Part(Bone bone, int layers, double[] pivot, int scale) {
            this(bone, layers, null);
            this.offset(pivot, scale);
        }

        private void offset(double[] pivot, int scale) {
            double[] anchor = this.bone.anchor == null ? this.bone.pivot : this.bone.anchor;
            this.offset.set(anchor[0] + pivot[0] * scale, anchor[1] - pivot[1] * scale, anchor[2] - pivot[2] * scale);
        }

        private void include(Vector3f origin, Vector3f size, @Nullable Vector3f pivot) {
            // 直接用方块包围球保守估算可见范围，避免从已序列化的 JSON 反读并旋转八个顶点。
            double x = origin.x + size.x * 0.5;
            double y = origin.y + size.y * 0.5;
            double z = origin.z + size.z * 0.5;
            double extent = size.length() * 0.5;
            if (pivot != null) {
                extent += Vector3d.distance(x, y, z, pivot.x, pivot.y, pivot.z);
                x = pivot.x;
                y = pivot.y;
                z = pivot.z;
            }
            double[] joint = this.bone.pivot;
            double distance = Vector3d.distance(x, y, z, joint[0], joint[1], joint[2]);
            this.radius = Math.max(this.radius, extent + distance + Vector3d.distance(joint[0], joint[1], joint[2], 0, 16, 0));
        }

        private void attach() {
            this.offset(this.bounds.pivot(), 1);
            this.radius += this.offset.length();
            for (JsonArray layer : this.cubes) {
                if (layer == null) {
                    continue;
                }
                for (JsonElement element : layer) {
                    JsonObject cube = element.getAsJsonObject();
                    this.translate(cube, "origin");
                    if (cube.has("pivot")) {
                        this.translate(cube, "pivot");
                    }
                }
            }
        }

        private void translate(JsonObject cube, String key) {
            JsonArray source = cube.getAsJsonArray(key);
            cube.add(key, vector(source.get(0).getAsDouble() + this.offset.x, source.get(1).getAsDouble() + this.offset.y, source.get(2).getAsDouble() + this.offset.z));
        }
    }

    private static final class Bounds {
        private final Vector3d minimum = new Vector3d(Double.POSITIVE_INFINITY);
        private final Vector3d maximum = new Vector3d(Double.NEGATIVE_INFINITY);

        private void add(Cube cube, Vector3f origin, Vector3f size, Vector3d pivot, @Nullable Matrix3d rotation) {
            Vector3d point = new Vector3d();
            for (int i = 0; i < 8; i++) {
                boolean x = (i & 1) != 0;
                boolean y = (i & 2) != 0;
                boolean z = (i & 4) != 0;
                // 与 Java 烘焙一致，只统计有贴图的面用到的顶点。基岩版的 X 轴已翻转。
                if (!cube.faces().containsKey(x ? "west" : "east")
                        && !cube.faces().containsKey(y ? "up" : "down")
                        && !cube.faces().containsKey(z ? "south" : "north")) {
                    continue;
                }
                point.set(origin).add(x ? size.x : 0, y ? size.y : 0, z ? size.z : 0);
                if (rotation != null) {
                    rotation.transform(point.sub(pivot)).add(pivot);
                }
                this.minimum.min(point);
                this.maximum.max(point);
            }
        }

        private double[] pivot() {
            return new double[]{-(this.minimum.x + this.maximum.x) / 2, this.minimum.y, (this.minimum.z + this.maximum.z) / 2};
        }
    }
}
