package net.momirealms.craftengine.core.pack.equipment3d;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.core.entity.EquipmentSlot;
import net.momirealms.craftengine.core.pack.bedrock.model.BedrockElementGeometry;
import net.momirealms.craftengine.core.pack.bedrock.model.BedrockModelTransform;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DModel.Cube;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DModel.FaceDef;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DModel.Group;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DModel.Node;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DModel.Transform;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Matrix4d;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static net.momirealms.craftengine.core.pack.equipment3d.Equipment3DModel.nonZero;
import static net.momirealms.craftengine.core.pack.equipment3d.Equipment3DModelJson.rounded;
import static net.momirealms.craftengine.core.pack.equipment3d.Equipment3DModelJson.vector;

final class BedrockArmorGeometry {
    private static final Bone[] HUMANOID = {Bone.ROOT, Bone.WAIST, Bone.BODY, Bone.HEAD, Bone.RIGHT_ARM, Bone.LEFT_ARM, Bone.RIGHT_LEG, Bone.LEFT_LEG};
    private static final Bone[] WINGS = {Bone.WING_BODY, Bone.LEFT_WING, Bone.RIGHT_WING, Bone.LEFT_WING_MODEL, Bone.RIGHT_WING_MODEL};
    private final Equipment3DModel model;
    private final boolean wings;
    private final EquipmentSlot slot;
    private final BedrockArmorAtlas atlas;
    private final Map<Bone, JsonArray> cubes = new EnumMap<>(Bone.class);
    private final Map<Bone, Bounds> inferred = new EnumMap<>(Bone.class);
    private final boolean inferBodyPivot;

    private BedrockArmorGeometry(Equipment3DModel model, EquipmentSlot slot, BedrockArmorAtlas atlas) {
        this.model = model;
        this.wings = model.type().equals("wings");
        this.slot = slot;
        this.atlas = atlas;
        this.inferBodyPivot = !this.wings && (slot == EquipmentSlot.CHEST || slot == EquipmentSlot.LEGS) && !model.pivots().containsKey(Bone.BODY.part);
    }

    @Nullable
    static JsonObject create(Equipment3DModel model, EquipmentSlot slot, BedrockArmorAtlas atlas, String identifier) {
        if (!model.type().equals("humanoid") && !(slot == EquipmentSlot.CHEST && model.type().equals("wings"))) {
            return null;
        }
        BedrockArmorGeometry geometry = new BedrockArmorGeometry(model, slot, atlas);
        geometry.collect(model.outliner(), -1, Transform.IDENTITY, null);
        return geometry.write(identifier);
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
                this.collect(group.children(), group.part() < 0 ? part : group.part(), group.transform(), child);
            } else if (node instanceof Cube cube) {
                Bone bone = this.bone(part);
                // 腰部和躯干共享推算的支点，分槽导出时也要先统计另一槽的顶点。
                if (bone != null || (this.inferBodyPivot && (part == 0 || part == 8))) {
                    this.addCube(bone, cube, transform, pose);
                }
            }
        }
    }

    @Nullable
    private Bone bone(int part) {
        if (this.wings) {
            return switch (part) {
                case 0 -> Bone.RIGHT_WING_MODEL;
                case 1 -> Bone.LEFT_WING_MODEL;
                default -> null;
            };
        }
        return switch (this.slot) {
            case HEAD -> part == 1 ? Bone.HEAD : null;
            case CHEST -> switch (part) {
                case 0 -> Bone.BODY;
                case 2 -> Bone.RIGHT_ARM;
                case 3 -> Bone.LEFT_ARM;
                default -> null;
            };
            case LEGS -> switch (part) {
                case 4 -> Bone.RIGHT_LEG;
                case 5 -> Bone.LEFT_LEG;
                case 8 -> Bone.BODY;
                default -> null;
            };
            case FEET -> part == 6 ? Bone.RIGHT_LEG : (part == 7 ? Bone.LEFT_LEG : null);
            default -> null;
        };
    }

    @Nullable
    private double[] pivot(Bone bone) {
        int part = this.slot == EquipmentSlot.FEET ? bone.part + 2 : bone.part;
        return this.model.pivots().get(part);
    }

    private void addCube(@Nullable Bone bone, Cube cube, Transform transform, @Nullable Matrix4d pose) {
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
        Bone anchor = bone == null ? Bone.BODY : bone;
        if (anchor != Bone.HEAD && this.pivot(anchor) == null) {
            this.inferred.computeIfAbsent(anchor, ignored -> new Bounds()).add(cube, origin, size, pivot, matrix);
        }
        if (bone == null) {
            return;
        }
        JsonObject faces = new JsonObject();
        for (Map.Entry<String, FaceDef> entry : cube.faces().entrySet()) {
            String direction = entry.getKey();
            boolean visible = switch (direction) {
                case "north", "south" -> size.x != 0 && size.y != 0;
                case "east", "west" -> size.z != 0 && size.y != 0;
                case "up", "down" -> size.x != 0 && size.z != 0;
                default -> false;
            };
            if (visible) {
                JsonObject face = this.atlas.face(direction, entry.getValue());
                if (face != null) {
                    faces.add(direction, face);
                }
            }
        }
        if (faces.isEmpty()) {
            return;
        }
        Vector3f rotation = null;
        if (matrix != null) {
            rotation = BedrockModelTransform.rotationAngles(matrix);
            rotation.set((float) rounded(rotation.x), (float) rounded(rotation.y), (float) rounded(rotation.z));
        }
        BedrockElementGeometry.addCube(
                this.cubes.computeIfAbsent(bone, ignored -> new JsonArray()),
                origin,
                size,
                faces,
                rotation == null ? null : new Vector3f(pivot),
                rotation
        );
    }

    @Nullable
    private JsonObject write(String identifier) {
        if (this.cubes.isEmpty()) {
            return null;
        }
        JsonArray bones = new JsonArray();
        double radius = 16;
        for (Bone bone : this.wings ? WINGS : HUMANOID) {
            JsonArray geometry = this.cubes.get(bone);
            if (geometry == null && !this.wings && bone != Bone.ROOT && bone != Bone.WAIST && bone != Bone.BODY) {
                continue;
            }
            JsonObject node = new JsonObject();
            node.addProperty("name", bone.name);
            if (bone.parent != null) {
                node.addProperty("parent", bone.parent.name);
            }
            // 原版动画将翼深度放大两倍。子骨骼绕翼盒中心压回一半，避免旋转方块变形。
            node.add("pivot", vector(bone.x, bone.y, this.wings && bone.part >= 0 ? 1 : 0));
            if (geometry != null) {
                radius = Math.max(radius, this.attach(bone, geometry));
                node.add("cubes", geometry);
            }
            bones.add(node);
        }
        if (this.wings) {
            radius = (radius + 8) * 1.067;
        }
        JsonObject description = new JsonObject();
        description.addProperty("identifier", identifier);
        description.addProperty("texture_width", this.atlas.width());
        description.addProperty("texture_height", this.atlas.height());
        description.addProperty("visible_bounds_width", Math.ceil(radius / 8));
        description.addProperty("visible_bounds_height", Math.ceil(radius / 8));
        description.add("visible_bounds_offset", vector(0, 1, 0));
        JsonObject result = new JsonObject();
        result.add("description", description);
        result.add("bones", bones);
        return result;
    }

    private double attach(Bone bone, JsonArray geometry) {
        // Bounds are returned in Java item space. Standalone helmets use the head writer's pivot in model pixels.
        Vector3f min = new Vector3f(Float.POSITIVE_INFINITY);
        Vector3f max = new Vector3f(Float.NEGATIVE_INFINITY);
        BedrockElementGeometry.bounds(geometry, min, max, null);
        double[] pivot = this.pivot(bone);
        int scale = 16;
        if (pivot == null) {
            pivot = bone == Bone.HEAD ? this.model.headPivot() : this.inferred.get(bone).pivot();
            scale = 1;
        }
        double x = bone.x + pivot[0] * scale;
        double y = bone.y - pivot[1] * scale;
        double z = -pivot[2] * scale;
        if (x != 0 || y != 0 || z != 0) {
            for (JsonElement element : geometry) {
                JsonObject cube = element.getAsJsonObject();
                translate(cube, "origin", x, y, z);
                if (cube.has("pivot")) {
                    translate(cube, "pivot", x, y, z);
                }
            }
        }
        double dx = Math.max(Math.abs(8 - min.x + x - bone.x), Math.abs(8 - max.x + x - bone.x));
        double dy = Math.max(Math.abs(min.y + y - bone.y), Math.abs(max.y + y - bone.y));
        double dz = Math.max(Math.abs(min.z - 8 + z), Math.abs(max.z - 8 + z));
        return Math.sqrt(dx * dx + dy * dy + dz * dz) + Math.hypot(bone.x, bone.y - 16);
    }

    private static void translate(JsonObject cube, String key, double x, double y, double z) {
        JsonArray source = cube.getAsJsonArray(key);
        cube.add(key, vector(source.get(0).getAsDouble() + x, source.get(1).getAsDouble() + y, source.get(2).getAsDouble() + z));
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

    private enum Bone {
        ROOT("root", null, -1, 0, 0),
        WAIST("waist", ROOT, -1, 0, 12),
        BODY("body", WAIST, 0, 0, 24),
        HEAD("head", BODY, 1, 0, 24),
        RIGHT_ARM("rightArm", BODY, 2, -5, 22),
        LEFT_ARM("leftArm", BODY, 3, 5, 22),
        RIGHT_LEG("rightLeg", ROOT, 4, -1.9, 12),
        LEFT_LEG("leftLeg", ROOT, 5, 1.9, 12),
        WING_BODY("body", null, -1, 0, 24),
        LEFT_WING("left_wing", WING_BODY, -1, 0, 24),
        RIGHT_WING("right_wing", WING_BODY, -1, 0, 24),
        LEFT_WING_MODEL("ce_left_wing", LEFT_WING, 1, 0, 20),
        RIGHT_WING_MODEL("ce_right_wing", RIGHT_WING, 0, 0, 20);

        private final String name;
        private final Bone parent;
        private final int part;
        private final double x;
        private final double y;

        Bone(String name, @Nullable Bone parent, int part, double x, double y) {
            this.name = name;
            this.parent = parent;
            this.part = part;
            this.x = x;
            this.y = y;
        }
    }
}
