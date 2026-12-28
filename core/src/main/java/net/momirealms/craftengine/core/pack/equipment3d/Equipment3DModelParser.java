package net.momirealms.craftengine.core.pack.equipment3d;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DModel.*;
import net.momirealms.craftengine.core.util.GsonHelper;
import org.jetbrains.annotations.Nullable;

import java.util.*;

import static net.momirealms.craftengine.core.util.GsonHelper.*;

final class Equipment3DModelParser {
    private static final JsonObject EMPTY_OBJECT = new JsonObject();
    private static final JsonArray EMPTY_ARRAY = new JsonArray();
    private final List<Texture> textures = new ArrayList<>();
    private final Map<String, Integer> textureIds = new HashMap<>();
    private final Map<String, JsonObject> definitions = new LinkedHashMap<>();
    private final Map<String, Cube> elements = new LinkedHashMap<>();
    private final Set<String> nonCubes = new HashSet<>();
    private final JsonArray outliner;
    private final JsonObject tags;
    private final JsonObject metadata;
    private final String declaredType;

    Equipment3DModelParser(JsonObject root) {
        this.outliner = array(root, "outliner");
        this.tags = object(object(root, "objcubed"), "bodyPartTags");
        // Blockbench 也可能把扩展数据保存在 unhandled_root_fields 中
        JsonObject direct = object(root, "equipment3d");
        JsonObject saved = object(object(root, "unhandled_root_fields"), "equipment3d");
        JsonObject extension = direct.isEmpty() ? saved : direct;
        this.metadata = object(direct.has("groups") ? direct : saved, "groups");
        this.declaredType = getAsString(root.get("equipment3d_model_type"), getAsString(extension.get("model_type"), ""));
        this.readTextures(root);
        for (JsonElement entry : array(root, "groups")) {
            if (entry instanceof JsonObject group) {
                this.definitions.put(getAsString(group.get("uuid"), ""), group);
            }
        }
        for (JsonElement entry : array(root, "elements")) {
            if (!(entry instanceof JsonObject element) || !getAsBoolean(element.get("export"), true)) {
                continue;
            }
            String id = getAsString(element.get("uuid"), "");
            if ("cube".equalsIgnoreCase(getAsString(element.get("type"), "cube"))) {
                this.elements.put(id, this.readCube(element));
            } else {
                this.nonCubes.add(id);
            }
        }
    }

    List<Equipment3DModel> parse() {
        // 按根组名称拆分骨骼模型，各模型共用原工程的贴图索引
        Map<String, JsonArray> roots = new LinkedHashMap<>();
        for (JsonElement entry : this.outliner) {
            JsonObject group = this.resolveGroup(entry);
            if (group == null) {
                continue;
            }
            JsonObject definition = this.definition(group);
            String name = getAsString(group.get("name"), getAsString(definition.get("name"), ""));
            Equipment3DProfile profile = Equipment3DProfile.root(name);
            if (profile != null) {
                roots.computeIfAbsent(profile.type(), ignored -> new JsonArray()).add(group);
            }
        }
        if (roots.isEmpty()) {
            // 没有匹配的根组时，将整个工程视作一个模型，优先使用声明的类型
            Set<String> names = new HashSet<>();
            this.definitions.values().forEach(group -> names.add(Equipment3DProfile.normalize(getAsString(group.get("name"), ""))));
            collectNames(this.outliner, names);
            return List.of(new Target(Equipment3DProfile.detect(this.declaredType, names)).read(this.outliner, false));
        }
        List<Equipment3DModel> models = new ArrayList<>(roots.size());
        roots.forEach((type, nodes) -> models.add(new Target(Equipment3DProfile.root(type)).read(nodes, true)));
        return models;
    }

    private static void collectNames(JsonArray nodes, Set<String> names) {
        for (JsonElement entry : nodes) {
            if (entry instanceof JsonObject group) {
                names.add(Equipment3DProfile.normalize(getAsString(group.get("name"), "")));
                collectNames(array(group, "children"), names);
            }
        }
    }

    @Nullable
    private JsonObject resolveGroup(JsonElement entry) {
        if (entry instanceof JsonObject group) {
            return group;
        }
        return this.definitions.get(getAsString(entry, null));
    }

    private JsonObject definition(JsonObject group) {
        return this.definitions.getOrDefault(getAsString(group.get("uuid"), null), group);
    }

    private void readTextures(JsonObject root) {
        JsonObject resolution = object(root, "resolution");
        int width = getAsInt(resolution.get("width"), 16);
        int height = getAsInt(resolution.get("height"), 16);
        JsonObject mcmetas = object(root, "mcmetas");
        boolean freeFormat = "free".equals(getAsString(object(root, "meta").get("model_format"), ""));
        for (JsonElement entry : array(root, "textures")) {
            JsonObject texture = entry instanceof JsonObject value ? value : EMPTY_OBJECT;
            int index = this.textures.size();
            String uuid = getAsString(texture.get("uuid"), "");
            int uvWidth = getAsInt(texture.get("uv_width"), width);
            int uvHeight = getAsInt(texture.get("uv_height"), height);
            JsonObject mcmeta = mcmetas.get(uuid) instanceof JsonObject value ? value : animation(texture, uvWidth, uvHeight, freeFormat);
            this.textures.add(new Texture(
                    index,
                    getAsString(texture.get("name"), ""),
                    getAsString(texture.get("source"), null),
                    uvWidth,
                    uvHeight,
                    mcmeta
            ));
            this.textureIds.putIfAbsent(uuid, index);
        }
    }

    @Nullable
    private static JsonObject animation(JsonObject texture, int uvWidth, int uvHeight, boolean freeFormat) {
        int width = getAsInt(texture.get("width"), 0);
        int height = getAsInt(texture.get("height"), 0);
        if (width <= 0 || height <= 0 || uvWidth <= 0 || uvHeight <= 0) {
            return null;
        }
        // 用单帧 UV 与整图的宽高比推算竖排帧数，向上取整前预留 0.05 帧的误差
        int frameCount = (int) Math.ceil(((double) uvWidth / uvHeight) / ((double) width / height) - 0.05);
        if (frameCount <= 1) {
            return null;
        }
        if (frameCount > 65536) {
            throw new IllegalArgumentException("An animation cannot contain more than 65536 frames");
        }
        JsonObject settings = new JsonObject();
        int ticksPerFrame = freeFormat ? (int) Math.round(20 / Math.max(1, getAsDouble(texture.get("fps"), 10))) : getAsInt(texture.get("frame_time"), 1);
        settings.addProperty("frametime", Math.max(1, ticksPerFrame));
        if (uvWidth != uvHeight) {
            settings.addProperty("width", uvWidth);
            settings.addProperty("height", uvHeight);
        }
        if (getAsBoolean(texture.get("frame_interpolate"), false)) {
            settings.addProperty("interpolate", true);
        }
        JsonArray frames = frameOrder(texture, frameCount);
        if (!frames.isEmpty()) {
            settings.add("frames", frames);
        }
        return GsonHelper.createObject("animation", settings);
    }

    private static JsonArray frameOrder(JsonObject texture, int frameCount) {
        JsonArray frames = new JsonArray();
        switch (getAsString(texture.get("frame_order_type"), "loop")) {
            case "backwards" -> {
                for (int i = frameCount - 1; i >= 0; i--) {
                    frames.add(i);
                }
            }
            case "back_and_forth" -> {
                for (int i = 0; i < frameCount; i++) {
                    frames.add(i);
                }
                // 反向播放时跳过首尾两帧，避免循环衔接时重复停留
                for (int i = frameCount - 2; i > 0; i--) {
                    frames.add(i);
                }
            }
            case "custom" -> customFrames(frames, getAsString(texture.get("frame_order"), ""), frameCount);
        }
        return frames;
    }

    private static void customFrames(JsonArray frames, String order, int frameCount) {
        for (String token : order.trim().split("\\s+")) {
            String[] pair = token.split(":", 3);
            try {
                int index = Integer.parseInt(pair[0]);
                if (index < 0 || index >= frameCount) {
                    continue;
                }
                if (pair.length == 1) {
                    frames.add(index);
                } else {
                    int time = Integer.parseInt(pair[1]);
                    if (time > 0) {
                        JsonObject frame = new JsonObject();
                        frame.addProperty("index", index);
                        frame.addProperty("time", time);
                        frames.add(frame);
                    }
                }
            } catch (NumberFormatException ignored) {
            }
        }
    }

    private Cube readCube(JsonObject element) {
        Map<String, FaceDef> faces = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> entry : object(element, "faces").entrySet()) {
            if (!(entry.getValue() instanceof JsonObject face) || !(face.get("texture") instanceof JsonPrimitive texture)) {
                continue;
            }
            int index = texture.isNumber() ? texture.getAsInt() : this.textureIds.getOrDefault(texture.getAsString(), -1);
            JsonArray uv = array(face, "uv");
            if (index < 0 || index >= this.textures.size() || uv.size() < 4) {
                continue;
            }
            double[] coordinates = new double[4];
            for (int i = 0; i < 4; i++) {
                coordinates[i] = getAsDouble(uv.get(i), 0);
            }
            faces.put(entry.getKey(), new FaceDef(coordinates, index, getAsInt(face.get("rotation"), 0)));
        }
        return new Cube(
                getAsString(element.get("name"), ""),
                vector(element, "from", 0),
                vector(element, "to", 0),
                vector(element, "origin", 0),
                vector(element, "rotation", 0),
                vector(element, "stretch", 1),
                getAsDouble(element.get("inflate"), 0),
                faces
        );
    }

    private static JsonArray array(JsonObject parent, String key) {
        return parent.get(key) instanceof JsonArray array ? array : EMPTY_ARRAY;
    }

    private static JsonObject object(JsonObject parent, String key) {
        return parent.get(key) instanceof JsonObject object ? object : EMPTY_OBJECT;
    }

    private static double[] vector(JsonObject parent, String key, double fallback) {
        JsonArray values = array(parent, key);
        if (values.size() < 3) {
            return new double[]{fallback, fallback, fallback};
        }
        return new double[]{getAsDouble(values.get(0), fallback), getAsDouble(values.get(1), fallback), getAsDouble(values.get(2), fallback)};
    }

    private static Transform transform(JsonObject data, Transform fallback) {
        if (data.isEmpty()) {
            return fallback;
        }
        double[] scale = vector(data, "scale", 1);
        for (double component : scale) {
            if (!Double.isFinite(component) || Math.abs(component) < 1e-9) {
                return fallback;
            }
        }
        return new Transform(scale, vector(data, "offset", 0));
    }

    private final class Target {
        private final Equipment3DProfile profile;
        private final boolean omitChests;
        private final Map<String, Group> groups = new LinkedHashMap<>();
        private final List<Cube> cubes = new ArrayList<>();
        private int skipped;

        private Target(Equipment3DProfile profile) {
            this.profile = profile;
            this.omitChests = profile.type().equals("donkey_saddle") || profile.type().equals("mule_saddle");
        }

        private Equipment3DModel read(JsonArray roots, boolean grouped) {
            List<Node> outliner = new ArrayList<>();
            this.readNodes(roots, outliner, Transform.IDENTITY);
            // 先按部位标签确定旋转中心，再用组名补齐缺失部位，同优先级按 Blockbench 的定义顺序选取
            List<Group> ordered = new ArrayList<>(this.groups.size());
            for (String uuid : Equipment3DModelParser.this.definitions.keySet()) {
                Group group = this.groups.remove(uuid);
                if (group != null) {
                    ordered.add(group);
                }
            }
            ordered.addAll(this.groups.values());
            Map<Integer, double[]> pivots = new HashMap<>();
            double[] headPivot = null;
            for (Group group : ordered) {
                addPivot(pivots, group.taggedPart(), group);
                if (headPivot == null && this.profile.type().equals("humanoid") && group.part() == 1 && Equipment3DModel.nonZero(group.origin())) {
                    headPivot = group.transform().point(group.origin());
                }
            }
            for (Group group : ordered) {
                addPivot(pivots, this.profile.nameToPart(group.name()), group);
            }
            return new Equipment3DModel(
                    this.profile,
                    grouped,
                    Equipment3DModelParser.this.textures,
                    outliner,
                    this.cubes,
                    pivots,
                    headPivot != null ? headPivot : new double[]{0, 24, 0},
                    this.skipped
            );
        }

        private void readNodes(JsonArray nodes, List<Node> into, Transform parent) {
            for (JsonElement entry : nodes) {
                JsonObject group = Equipment3DModelParser.this.resolveGroup(entry);
                if (group == null) {
                    String id = getAsString(entry, null);
                    Cube cube = Equipment3DModelParser.this.elements.get(id);
                    if (cube != null) {
                        this.cubes.add(cube);
                        into.add(cube);
                    } else if (Equipment3DModelParser.this.nonCubes.contains(id)) {
                        this.skipped++;
                    }
                    continue;
                }
                JsonObject definition = Equipment3DModelParser.this.definition(group);
                String name = getAsString(definition.get("name"), "");
                if (this.omitChests) {
                    String key = Equipment3DProfile.normalize(name);
                    if (key.equals("left_chest") || key.equals("right_chest")) {
                        continue;
                    }
                }
                String uuid = getAsString(group.get("uuid"), "");
                JsonObject saved = object(Equipment3DModelParser.this.metadata, uuid);
                int tag = getAsInt(Equipment3DModelParser.this.tags.get(uuid), -1);
                if (tag < 0) {
                    tag = getAsInt(definition.get("objcubed_body_part"), -1);
                }
                boolean restPose = getAsBoolean(definition.get("equipment3d_rest_pose"), false)
                        || getAsBoolean(group.get("equipment3d_rest_pose"), false)
                        || getAsBoolean(saved.get("rest_pose"), false);
                // 从父组继承预览变换，再依次用组定义、层级节点和扩展数据中的有效值覆盖
                Transform transform = transform(object(definition, "equipment3d_display_transform"), parent);
                if (group != definition) {
                    transform = transform(object(group, "equipment3d_display_transform"), transform);
                }
                transform = transform(object(saved, "display_transform"), transform);
                Group bone = new Group(
                        name,
                        tag >= 0 ? tag : this.profile.nameToPart(name),
                        tag,
                        vector(definition, "origin", 0),
                        vector(definition, "rotation", 0),
                        restPose,
                        transform,
                        new ArrayList<>()
                );
                if (this.groups.put(uuid, bone) != null && !uuid.isEmpty()) {
                    throw new IllegalArgumentException("Duplicate Blockbench outliner group ID " + uuid);
                }
                into.add(bone);
                this.readNodes(array(group, "children"), bone.children(), transform);
            }
        }

        private static void addPivot(Map<Integer, double[]> pivots, int part, Group group) {
            if (part < 0 || pivots.containsKey(part)) {
                return;
            }
            double[] point = group.transform().point(group.origin());
            if (point[0] != 0 || point[1] != 0 || point[2] != 0) {
                // 盔甲顶点以方块为单位，单独导出的头盔物品模型仍使用原始像素单位
                for (int axis = 0; axis < 3; axis++) {
                    point[axis] /= 16;
                }
                pivots.put(part, point);
            }
        }
    }
}
