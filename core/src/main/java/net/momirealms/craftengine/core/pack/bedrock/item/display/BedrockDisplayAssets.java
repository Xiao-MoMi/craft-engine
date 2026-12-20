package net.momirealms.craftengine.core.pack.bedrock.item.display;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.momirealms.craftengine.bedrock.BedrockHeldItemType;
import net.momirealms.craftengine.bedrock.BedrockTintSource;
import net.momirealms.craftengine.core.pack.bedrock.BedrockResourceException;
import net.momirealms.craftengine.core.pack.bedrock.item.plan.ItemBindingRule;
import net.momirealms.craftengine.core.pack.bedrock.item.visual.BedrockItemGeometryBuilder;
import net.momirealms.craftengine.core.pack.bedrock.model.*;
import net.momirealms.craftengine.core.pack.bedrock.output.BedrockItemAssets;
import net.momirealms.craftengine.core.pack.bedrock.texture.TextureAnimation;
import net.momirealms.craftengine.core.pack.bedrock.texture.TextureData;
import net.momirealms.craftengine.core.pack.bedrock.texture.TextureUsage;
import net.momirealms.craftengine.core.plugin.locale.TranslationManager;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.ResourcePackUtils;
import net.momirealms.craftengine.core.util.VectorUtils;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

import static net.momirealms.craftengine.bedrock.BedrockPackLayout.*;
import static net.momirealms.craftengine.core.pack.bedrock.BedrockFormatVersions.*;
import static net.momirealms.craftengine.core.pack.bedrock.BedrockFormatVersions.ANIMATION;
import static net.momirealms.craftengine.core.util.GsonHelper.createObject;

final class BedrockDisplayAssets {
    private static final double DYE_BRIGHTNESS = 0.72;
    private static final String SHAPE_VARIABLE = "v.ce_shape";
    private static final String DYED_SHAPE = "v.ce_dye_shape";
    private static final String VISIBLE = "!v.ce_hidden";
    private static final String[] AXES = { "x", "y", "z" };
    private static final String[] RIG_BONES = { "yaw", "pitch", "translation", "left", "size", "right", "model_x", "model_y" };
    private static final JsonArray RIG = createRig();
    private static final String[] CUBE_POINTS = { "origin", "pivot" };
    private final JavaModelResources resources;
    private final Path root;
    private final String name;
    private final String texturePrefix;
    private final BedrockItemAssets itemAssets;
    private final JsonObject textures = new JsonObject();
    private final JsonObject tintSources = new JsonObject();
    private final JsonObject geometryNames = new JsonObject();
    private final JsonObject animations = new JsonObject();
    private final JsonObject animationNames = new JsonObject();
    private final JsonArray animate = new JsonArray();
    private final JsonObject controllers = new JsonObject();
    private final JsonArray activeControllers = new JsonArray();
    private final Map<TextureFrames, JsonArray> frames = new HashMap<>();
    private final Map<MaskKey, Int2ObjectMap<DisplayDyeMasks.Layer>> dyeMasks = new HashMap<>();
    private final Map<AtlasKey, AtlasTextures> dyeAtlases = new HashMap<>();
    private final Map<RenderPage, Map<Integer, Draw>> pages = new LinkedHashMap<>();
    private final Int2ObjectMap<HeadLayer> headLayers = new Int2ObjectLinkedOpenHashMap<>();
    private boolean hasDyeMasks;
    private int shapes;

    BedrockDisplayAssets(JavaModelResources resources, BedrockItemAssets itemAssets, String name) {
        this.resources = resources;
        this.itemAssets = itemAssets;
        this.root = itemAssets.root();
        this.name = name;
        this.texturePrefix = CRAFTENGINE_TEXTURES + '/' + name + '/';
    }

    JsonObject tintSources() {
        return this.tintSources;
    }

    @Nullable
    Key headModel(JsonArray contexts, JsonArray appearances) {
        if (!this.headLayers.isEmpty()) {
            for (JsonElement context : contexts) {
                int index = context.getAsInt();
                if (index != 0) {
                    int shape = appearances.get(index).getAsJsonArray().get(0).getAsInt();
                    HeadLayer head = this.headLayers.get(shape);
                    if (head != null) {
                        return head.model();
                    }
                }
            }
        }
        return null;
    }

    int add(List<BedrockItemDisplayGenerator.Part> parts, TextureUsage textureUsage, BedrockEntityDye dye) throws IOException {
        if (parts.isEmpty()) {
            // shape 0 会显示原物品；显式 empty 需要一个没有绘制控制器的独立 shape。
            return ++this.shapes;
        }
        BedrockItemGeometryBuilder mesh = new BedrockItemGeometryBuilder(this.resources.models(), this.resources.textures(), textureUsage, true);
        List<BedrockItemGeometry> partsCubes = new ArrayList<>(parts.size());
        try {
            for (BedrockItemDisplayGenerator.Part part : parts) {
                ItemBindingRule rule = new ItemBindingRule(List.of(), part.target(), part.transforms(), "");
                partsCubes.add(part.geometry() == null ? mesh.build(rule, true) : mesh.build(rule, true, part.geometry()));
            }
        } catch (BedrockResourceException.UnsupportedTint exception) {
            TranslationManager.warn("resource_pack.bedrock.item.tint_fallback", parts.getFirst().target().model().asString(), "display_entity");
            mesh = new BedrockItemGeometryBuilder(this.resources.models(), this.resources.textures(), textureUsage);
            partsCubes.clear();
            for (BedrockItemDisplayGenerator.Part part : parts) {
                ItemBindingRule rule = new ItemBindingRule(List.of(), part.target(), part.transforms(), "");
                partsCubes.add(part.geometry() == null ? mesh.build(rule, false) : mesh.build(rule, false, part.geometry()));
            }
        }
        List<BedrockItemGeometry.Material> materials = mesh.materials();
        if (materials.isEmpty()) {
            return 0;
        }
        Map<Integer, DisplayDyeAtlas.Layer> dyeLayers = materials.size() > 1
                && textureUsage == TextureUsage.ITEM
                && dye.maxLayers() > 0 ? DisplayDyeAtlas.merge(materials, partsCubes, parts, dye.maxLayers()) : Map.of();
        List<Map<String, JsonArray>> layersByPart = new ArrayList<>(partsCubes.size());
        for (BedrockItemGeometry geometry : partsCubes) {
            layersByPart.add(geometry.takeMaterialFaces());
        }
        int shape = ++this.shapes;
        if (BedrockTintSource.isDynamic(mesh.tintSource()) && mesh.tintSource() != BedrockTintSource.DYED_COLOR) {
            this.tintSources.addProperty(Integer.toString(shape), mesh.tintSource());
        }
        String condition = SHAPE_VARIABLE + " == " + shape;
        JsonObject channels = new JsonObject();
        for (int layer = 0; layer < materials.size(); layer++) {
            DisplayDyeAtlas.Layer prepared = dyeLayers.get(layer);
            DisplayDyeAtlas atlas = prepared == null ? null : prepared.atlas();
            if (atlas != null && layer != atlas.firstLayer()) {
                this.reserveAtlasPages(shape, layer, atlas, dye);
                continue;
            }
            String alias = "s" + shape + "l" + layer;
            String materialId = "layer" + layer;
            boolean head = materialId.equals(mesh.headMaterial());
            JsonObject modelRoot = bone("model_z", "model_y");
            JsonArray bones = rig(modelRoot);
            for (int i = 0; i < parts.size(); i++) {
                BedrockItemGeometry partGeometry = partsCubes.get(i);
                JsonArray cubes = layersByPart.get(i).get(materialId);
                if (cubes != null) {
                    if (head) {
                        this.headLayers.put(shape, new HeadLayer(layer, parts.get(i).target().headModel()));
                        head = false;
                    }
                    addPart(bones, modelRoot, channels, i, parts.get(i), cubes, partGeometry.transformation());
                }
            }
            this.writeGeometry(alias, bones);
            BedrockItemGeometry.Material material = materials.get(layer);
            if (atlas != null) {
                this.addAtlas(shape, layer, alias, bones, atlas, material.dyeColor(), dye);
            } else if (material.dyeColor() == null) {
                this.addDraw(shape, layer, alias, material.data(), material.color(), "");
            } else {
                this.addDraw(shape, layer, alias, material.data(), material.dyeColor(), dye.baseCondition(DISPLAY_DYE, false));
                for (int rgb : dye.prebakedColors()) {
                    this.addDraw(shape, layer, alias, material.data(), rgb, BedrockEntityDye.matches(DISPLAY_DYE, rgb));
                }
                if (dye.maxLayers() > 0) {
                    this.addDyeMasks(shape, layer, alias, material.data(), bones, dye, prepared);
                }
            }
        }
        if (!channels.isEmpty()) {
            String alias = "s" + shape;
            this.animation(alias, channels);
            this.animate.add(createObject(alias, new JsonPrimitive(condition)));
        }
        return shape;
    }

    private void writeGeometry(String alias, JsonArray bones) throws IOException {
        JsonObject description = new JsonObject();
        description.addProperty("identifier", "geometry." + this.name + "." + alias);
        description.addProperty("texture_width", 16);
        description.addProperty("texture_height", 16);
        JsonObject geometry = createObject("description", description);
        geometry.add("bones", bones);
        this.geometryNames.addProperty(alias, this.itemAssets.writeEntityGeometry(geometry));
    }

    private static JsonArray rig(JsonObject modelRoot) {
        JsonArray bones = new JsonArray(RIG.size() + 4);
        bones.addAll(RIG);
        bones.add(modelRoot);
        return bones;
    }

    private static JsonArray createRig() {
        JsonArray bones = new JsonArray(RIG_BONES.length);
        String parent = null;
        for (String name : RIG_BONES) {
            bones.add(bone(name, parent));
            parent = name;
        }
        return bones;
    }

    private static JsonObject bone(String name, String parent) {
        JsonObject bone = new JsonObject();
        bone.addProperty("name", name);
        if (parent != null) {
            bone.addProperty("parent", parent);
        }
        bone.add("pivot", VectorUtils.toJson(0, 0, 0));
        return bone;
    }

    private static void addPart(JsonArray bones, JsonObject modelRoot, JsonObject channels, int index, BedrockItemDisplayGenerator.Part part, JsonArray cubes, Matrix4fc transformation) {
        // 物品几何的中心在 (0,8,0)，展示实体的原点在 (0,0,0)。
        for (JsonElement value : cubes) {
            JsonObject cube = value.getAsJsonObject();
            for (String key : CUBE_POINTS) {
                JsonArray xyz = cube.getAsJsonArray(key);
                if (xyz != null) {
                    xyz.set(1, new JsonPrimitive(xyz.get(1).getAsFloat() - 8));
                }
            }
        }
        boolean identityMatrix = BedrockModelTransform.isIdentity(transformation);
        JavaModel.Transform pose = part.display();
        boolean identityPose = pose.equals(JavaModel.Transform.IDENTITY);
        if (identityMatrix && identityPose) {
            JsonObject parent = modelRoot;
            // 已有带变换的子骨骼时，保留一个同级节点，让重叠面仍按原部件顺序绘制。
            if (bones.get(bones.size() - 1) != modelRoot) {
                parent = bone("p" + index + "z", "model_z");
                bones.add(parent);
            }
            JsonArray existing = parent.getAsJsonArray("cubes");
            if (existing == null) {
                parent.add("cubes", cubes);
            } else {
                existing.addAll(cubes);
            }
            return;
        }
        String prefix = "p" + index;
        JsonObject x = bone(prefix + "x", "model_z");
        JsonObject y = bone(prefix + "y", prefix + "x");
        JsonObject z = bone(prefix + "z", prefix + "y");
        bones.add(x);
        bones.add(y);
        bones.add(z);
        if (identityMatrix) {
            z.add("cubes", cubes);
        } else {
            // cubes 已向下移 8，局部矩阵也必须换到展示实体的坐标原点。
            Matrix4f local = new Matrix4f().translation(0, -8, 0)
                    .mul(BedrockModelTransform.bedrockMatrix(transformation, 1)).translate(0, 8, 0);
            BedrockModelTransform.addBones(bones, channels, prefix + "z", prefix, cubes, local);
        }
        if (!identityPose) {
            int side = part.mirrored() ? -1 : 1;
            JsonObject first = new JsonObject();
            first.add("position", VectorUtils.toJson(-side * pose.translation().x, pose.translation().y, pose.translation().z));
            first.add("rotation", VectorUtils.toJson(-pose.rotation().x, 0, 0));
            channels.add(prefix + "x", first);
            channels.add(prefix + "y", createObject("rotation", VectorUtils.toJson(0, -side * pose.rotation().y, 0)));
            JsonObject last = createObject("rotation", VectorUtils.toJson(0, 0, side * pose.rotation().z));
            last.add("scale", VectorUtils.toJson(pose.scale()));
            channels.add(prefix + "z", last);
        }
    }

    private void addDraw(int shape, int layer, String alias, TextureData data, int color, String condition) throws IOException {
        TextureFrames key = new TextureFrames(data, color);
        JsonArray frames = this.frames.get(key);
        if (frames == null) {
            String texture = "t" + this.frames.size();
            frames = this.writeFrames(data, color, texture);
            this.frames.put(key, frames);
        }
        this.addDraw(shape, layer, alias, frames, data.animation(), condition, -1);
    }

    private JsonArray writeFrames(TextureData data, int color, String name) throws IOException {
        return this.itemAssets.textures().writeFrames(data, color, name, this.textures);
    }

    private void addAtlas(int shape, int layer, String alias, JsonArray bones, DisplayDyeAtlas atlas, int defaultColor, BedrockEntityDye dye) throws IOException {
        AtlasKey key = new AtlasKey(atlas.sources(), defaultColor, dye);
        AtlasTextures textures = this.dyeAtlases.get(key);
        if (textures == null) {
            String name = "a" + this.dyeAtlases.size();
            DisplayDyeAtlas.Image image = atlas.image();
            TextureData data = new TextureData(image.base(), null);
            JsonArray base = this.writeFrames(data, defaultColor, name);
            List<JsonArray> baked = new ArrayList<>(dye.prebakedColors().size());
            for (int rgb : dye.prebakedColors()) {
                baked.add(this.writeFrames(data, rgb, name + "_b" + Integer.toHexString(rgb)));
            }
            textures = new AtlasTextures(base, baked, image.writeMasks(name, this.texturePrefix, this.textures, this.root));
            this.dyeAtlases.put(key, textures);
        }
        this.addDraw(shape, layer, alias, textures.base(), null, dye.baseCondition(DISPLAY_DYE, false), -1);
        for (int i = 0; i < textures.baked().size(); i++) {
            this.addDraw(shape, layer, alias, textures.baked().get(i), null, BedrockEntityDye.matches(DISPLAY_DYE, dye.prebakedColors().get(i)), -1);
        }
        this.addMaskDraws(shape, layer, alias, bones, textures.masks(), null, dye);
    }

    private void addDyeMasks(int shape, int layer, String alias, TextureData data, JsonArray bones, BedrockEntityDye dye, @Nullable DisplayDyeAtlas.Layer prepared) throws IOException {
        DisplayDyeMasks source = prepared == null ? DisplayDyeMasks.from(data, bones) : prepared.masks();
        MaskKey key = new MaskKey(source, dye.maxLayers());
        Int2ObjectMap<DisplayDyeMasks.Layer> masks = this.dyeMasks.get(key);
        if (masks == null) {
            masks = source.writeLayers("m" + this.dyeMasks.size(), this.texturePrefix, this.textures, this.root, dye.maxLayers(), prepared == null ? null : prepared.palette(), true);
            this.dyeMasks.put(key, masks);
        }
        this.addMaskDraws(shape, layer, alias, bones, masks, data.animation(), dye);
    }

    private void addMaskDraws(int shape, int layer, String alias, JsonArray bones, Int2ObjectMap<DisplayDyeMasks.Layer> masks, TextureAnimation animation, BedrockEntityDye dye) throws IOException {
        String condition = dye.prebakedColors().isEmpty() ? "" : dye.dynamicCondition(DISPLAY_DYE, false);
        for (Int2ObjectMap.Entry<DisplayDyeMasks.Layer> entry : masks.int2ObjectEntrySet()) {
            int shade = entry.getIntKey();
            DisplayDyeMasks.Layer mask = entry.getValue();
            JsonArray filtered = DisplayDyeGeometry.filter(bones, mask);
            if (filtered.isEmpty()) {
                this.pages.putIfAbsent(RenderPage.of(shape, layer, mask.frames().size(), animation == null ? 0 : animation.sampleInterval(), condition, shade), null);
                continue;
            }
            String geometry = alias;
            if (filtered != bones) {
                geometry = alias + "d" + Integer.toHexString(shade);
                this.writeGeometry(geometry, filtered);
            }
            this.addDraw(shape, layer, geometry, mask.frames(), animation, condition, shade);
        }
    }

    private void reserveAtlasPages(int shape, int layer, DisplayDyeAtlas atlas, BedrockEntityDye dye) {
        // 后续形状可能在这些页上绘制重叠面。保留原页的首次出现顺序，始终空置的页不写入客户端。
        this.pages.putIfAbsent(RenderPage.of(shape, layer, 1, 0, dye.baseCondition(DISPLAY_DYE, false), -1), null);
        for (int rgb : dye.prebakedColors()) {
            this.pages.putIfAbsent(RenderPage.of(shape, layer, 1, 0, BedrockEntityDye.matches(DISPLAY_DYE, rgb), -1), null);
        }
        String condition = dye.prebakedColors().isEmpty() ? "" : dye.dynamicCondition(DISPLAY_DYE, false);
        for (int shade : atlas.shades()) {
            this.pages.putIfAbsent(RenderPage.of(shape, layer, 1, 0, condition, shade), null);
        }
    }

    private void addDraw(int shape, int layer, String alias, JsonArray frames, TextureAnimation animation, String dyeCondition, int shade) {
        RenderPage page = RenderPage.of(shape, layer, frames.size(), animation == null ? 0 : animation.sampleInterval(), dyeCondition, shade);
        this.pages.computeIfAbsent(page, ignored -> new TreeMap<>()).put(shape, new Draw(alias, frames));
    }

    private void writeControllers() {
        // 同一材质层按形状索引查表，避免每个展示实体每帧逐个判断包内所有家具的控制器。
        for (Map.Entry<RenderPage, Map<Integer, Draw>> entry : this.pages.entrySet()) {
            if (entry.getValue() != null) {
                this.hasDyeMasks |= entry.getKey().shade() >= 0;
                writeController(
                        entry.getKey(),
                        entry.getValue(),
                        "controller.render." + this.name + ".p" + this.controllers.size(),
                        this.controllers,
                        this.activeControllers,
                        false
                );
            }
        }
    }

    private static void writeController(
            RenderPage page,
            Map<Integer, Draw> draws,
            String id,
            JsonObject controllers,
            JsonArray active,
            boolean head
    ) {
        int first = Collections.min(draws.keySet());
        int last = Collections.max(draws.keySet());
        JsonArray meshes = new JsonArray();
        JsonArray textures = head ? null : new JsonArray();
        Draw fallback = draws.get(last);
        int gapEnd = first;
        int gapSize = 0;
        int previous = first;
        for (int shape : draws.keySet()) {
            int skipped = shape - previous - 1;
            if (skipped > gapSize) {
                gapSize = skipped;
                gapEnd = shape;
            }
            previous = shape;
        }
        // 稀疏页只折叠最大的空段；可见性条件已排除空槽，至多增加一次索引修正。
        boolean compact = gapSize * (page.frames() + 1) >= 8;
        for (int i = first; i <= last; i++) {
            if (compact && i == gapEnd - gapSize) {
                i = gapEnd;
            }
            Draw draw = draws.getOrDefault(i, fallback);
            meshes.add("Geometry." + draw.geometry());
            if (!head) {
                textures.addAll(draw.frames());
            }
        }
        String index = "(" + SHAPE_VARIABLE + " - " + first + (compact ? " - (" + SHAPE_VARIABLE + " >= " + gapEnd + " ? " + gapSize + " : 0)" : "") + ")";
        JsonObject controller = new JsonObject();
        controller.addProperty("geometry", ResourcePackUtils.selectBedrockResource(controller, "geometries", "array.meshes", meshes, index));
        JsonArray materials = new JsonArray();
        materials.add(createObject("*", new JsonPrimitive("Material.default")));
        controller.add("materials", materials);
        if (page.shade() >= 0) {
            controller.add("overlay_color", displayColor(page.shade()));
        }
        if (!head) {
            String sample = page.interval() == 0 ? index : index + " * " + page.frames() + " + math.mod(math.floor(query.life_time * 20 / " + page.interval() + "), " + page.frames() + ")";
            JsonArray selected = new JsonArray();
            selected.add(ResourcePackUtils.selectBedrockResource(controller, "textures", "array.frames", textures, sample));
            controller.add("textures", selected);
        }
        controllers.add(id, controller);
        String condition;
        if (page.shade() >= 0) {
            condition = shapeCondition(DYED_SHAPE, first, last, draws);
        } else {
            condition = VISIBLE + " && " + shapeCondition(SHAPE_VARIABLE, first, last, draws);
        }
        if (!page.dyeCondition().isEmpty()) {
            condition += " && (" + page.dyeCondition() + ")";
        }
        active.add(createObject(id, new JsonPrimitive(condition)));
    }

    private void writeHeadDisplay(JsonObject displays, JsonObject materials) throws IOException {
        JsonObject textures = new JsonObject();
        JsonObject geometry = new JsonObject();
        JsonArray active = new JsonArray();
        JsonObject fixed = new JsonObject();
        JsonObject heads = new JsonObject();
        Map<Integer, Draw> fixedDraws = new TreeMap<>();
        Map<Integer, Draw> headDraws = new TreeMap<>();
        boolean dyed = false;
        // 复用原展示的分层顺序和几何。扩展只为动态头层补皮肤数组，其余层继续使用主包控制器。
        for (Map.Entry<RenderPage, Map<Integer, Draw>> entry : this.pages.entrySet()) {
            RenderPage page = entry.getKey();
            if (entry.getValue() == null) {
                continue;
            }
            for (Map.Entry<Integer, Draw> draw : entry.getValue().entrySet()) {
                HeadLayer head = this.headLayers.get(draw.getKey().intValue());
                if (head == null) {
                    continue;
                }
                Draw value = draw.getValue();
                geometry.add(value.geometry(), this.geometryNames.get(value.geometry()));
                if (head.layer() == page.layer()) {
                    headDraws.put(draw.getKey(), value);
                } else {
                    fixedDraws.put(draw.getKey(), value);
                    for (JsonElement frame : value.frames()) {
                        String name = frame.getAsString().substring("Texture.".length());
                        textures.add(name, this.textures.get(name));
                    }
                }
            }
            if (!fixedDraws.isEmpty()) {
                dyed |= page.shade() >= 0;
                writeController(
                        page,
                        fixedDraws,
                        "controller.render.item_display.head.p" + fixed.size(),
                        fixed,
                        active,
                        false
                );
                fixedDraws.clear();
            }
            if (!headDraws.isEmpty()) {
                writeController(
                        page,
                        headDraws,
                        "controller.render.ce_display_head.p" + heads.size(),
                        heads,
                        active,
                        true
                );
                headDraws.clear();
            }
        }
        JsonArray shapes = new JsonArray(this.headLayers.size());
        JsonObject animations = new JsonObject();
        JsonArray animate = new JsonArray();
        for (int shape : this.headLayers.keySet()) {
            shapes.add(shape);
            String alias = "s" + shape;
            if (this.animationNames.has(alias)) {
                animations.add(alias, this.animationNames.get(alias));
                animate.add(createObject(alias, new JsonPrimitive(SHAPE_VARIABLE + " == " + shape)));
            }
        }
        animations.add("pose", this.animationNames.get("pose"));
        animate.add("pose");
        JsonObject description = new JsonObject();
        description.addProperty("identifier", DISPLAY_HEAD_IDENTIFIER);
        description.add("materials", materials);
        description.add("textures", textures);
        description.add("geometry", geometry);
        description.add("animations", animations);
        description.add("scripts", displayScripts(animate, dyed));
        description.add("render_controllers", active);
        ResourcePackUtils.writeBedrockJson(CLIENT_ENTITY, "minecraft:client_entity", createObject("description", description), this.root.resolve("entity/item_display_head.entity.json"));
        if (!fixed.isEmpty()) {
            ResourcePackUtils.writeBedrockJson(RENDER_CONTROLLER, "render_controllers", fixed, this.root.resolve("render_controllers/item_display_head.json"));
        }
        displays.add("head_shapes", shapes);
        displays.add("head_controllers", heads);
    }

    private static JsonObject displayScripts(JsonArray animate, boolean dyed) {
        JsonObject scripts = BedrockDisplayInterpolation.scripts(animate);
        scripts.getAsJsonArray("pre_animation").add(SHAPE_VARIABLE + " = q.property('ce:shape');");
        if (dyed) {
            addDyeScript(scripts);
        }
        return scripts;
    }

    private static String shapeCondition(String variable, int first, int last, Map<Integer, Draw> draws) {
        StringJoiner present = new StringJoiner(" || ", "(", ")");
        StringJoiner exceptGaps = new StringJoiner(" && ", "(", ")");
        exceptGaps.add(shapeRange(variable, first, last, true));
        // 同一页可以列出有绘制的区间，也可以在页边界内排除空洞。两种条件选较短的一个。
        for (int start = first; start <= last;) {
            boolean included = draws.containsKey(start);
            int end = start;
            while (end < last && draws.containsKey(end + 1) == included) {
                end++;
            }
            (included ? present : exceptGaps).add(shapeRange(variable, start, end, included));
            start = end + 1;
        }
        return present.length() <= exceptGaps.length() ? present.toString() : exceptGaps.toString();
    }

    private static String shapeRange(String variable, int first, int last, boolean included) {
        if (first == last) {
            return variable + (included ? " == " : " != ") + first;
        }
        if (included) {
            return variable + " >= " + first + " && " + variable + " <= " + last;
        }
        return "(" + variable + " < " + first + " || " + variable + " > " + last + ")";
    }

    void finish(JsonObject displays) throws IOException {
        JsonObject empty = createObject("description", createObject("identifier", new JsonPrimitive("geometry." + this.name + ".empty")));
        JsonObject emptyDescription = empty.getAsJsonObject("description");
        emptyDescription.addProperty("visible_bounds_width", 4);
        emptyDescription.addProperty("visible_bounds_height", 4);
        emptyDescription.add("visible_bounds_offset", VectorUtils.toJson(0, 0, 0));
        JsonArray emptyBones = rig(bone("model_z", "model_y"));
        emptyBones.add(bone("held_z", "model_z"));
        emptyBones.add(bone("held_y", "held_z"));
        emptyBones.add(bone("held_x", "held_y"));
        emptyBones.add(bone("rightitem", "held_x"));
        empty.add("bones", emptyBones);
        String emptyId = this.itemAssets.writeEntityGeometry(empty);
        this.geometryNames.addProperty("empty", emptyId);
        this.writeControllers();
        JsonObject held = new JsonObject();
        held.addProperty("geometry", "Geometry.empty");
        JsonArray heldMaterials = new JsonArray();
        heldMaterials.add(createObject("*", new JsonPrimitive("Material.default")));
        held.add("materials", heldMaterials);
        JsonArray heldTextures = new JsonArray();
        heldTextures.add("Texture.default");
        held.add("textures", heldTextures);
        this.textures.addProperty("default", "textures/items/apple");
        String heldController = "controller.render." + this.name + ".held";
        this.controllers.add(heldController, held);
        this.activeControllers.add(createObject(heldController, new JsonPrimitive(VISIBLE + " && " + SHAPE_VARIABLE + " == 0")));
        JsonObject rig = new JsonObject();
        JsonArray yaw = new JsonArray();
        yaw.add(0);
        // 载体的偏航已应用到乘客，骨骼只需补上从载体朝向到目标朝向的差值
        yaw.add("((v.ce_billboard == 1 || v.ce_billboard == 3) ? q.camera_rotation(1) - 180 : q.property('ce:yaw')) - q.ride_body_y_rotation");
        yaw.add(0);
        rig.add("yaw", createObject("rotation", yaw));
        JsonArray pitch = new JsonArray();
        pitch.add("v.ce_billboard >= 2 ? -q.camera_rotation(0) : q.property('ce:pitch')");
        pitch.add(0);
        pitch.add(0);
        rig.add("pitch", createObject("rotation", pitch));
        rig.add("translation", interpolatedVector("position", "pos"));
        rig.add("left", interpolatedVector("rotation", "left"));
        JsonArray size = new JsonArray(AXES.length);
        for (String axis : AXES) {
            size.add("v.ce_hidden ? 0 : v.ce_size_" + axis);
        }
        rig.add("size", createObject("scale", size));
        rig.add("right", interpolatedVector("rotation", "right"));
        for (int i = 0; i < AXES.length; i++) {
            String axis = AXES[i];
            JsonObject bone = i == 0 ? propertyVector("position", "model_pos") : new JsonObject();
            JsonArray angles = VectorUtils.toJson(0, 0, 0);
            angles.set(i, new JsonPrimitive("query.property('ce:model_rot_" + axis + "')"));
            bone.add("rotation", angles);
            if (i == AXES.length - 1) {
                bone.add("scale", propertyVector("scale", "model_size").get("scale"));
            }
            rig.add("model_" + axis, bone);
        }
        this.animation("pose", rig);
        this.animate.add("pose");
        JsonObject description = new JsonObject();
        description.addProperty("identifier", ID_PREFIX + this.name);
        description.addProperty("enable_attachables", true);
        JsonObject materials = createObject("default", new JsonPrimitive("entity_alphatest_one_sided"));
        description.add("materials", materials);
        description.add("textures", this.textures);
        description.add("geometry", this.geometryNames);
        description.add("animations", this.animationNames);
        description.add("scripts", displayScripts(this.animate, this.hasDyeMasks));
        description.add("render_controllers", this.activeControllers);
        ResourcePackUtils.writeBedrockJson(CLIENT_ENTITY, "minecraft:client_entity", createObject("description", description), this.root.resolve("entity/" + this.name + ".entity.json"));
        if (!this.headLayers.isEmpty()) {
            this.writeHeadDisplay(displays, materials);
        }
        JsonObject heldDescription = new JsonObject();
        heldDescription.addProperty("identifier", ID_PREFIX + this.name + "_held");
        heldDescription.addProperty("enable_attachables", true);
        heldDescription.add("materials", materials);
        heldDescription.add("textures", createObject("default", new JsonPrimitive("textures/items/apple")));
        // 普通手持物品需要单几何载体，不能与 CE 模型的多几何渲染控制器共用实体定义。
        heldDescription.add("geometry", createObject("default", new JsonPrimitive(emptyId)));
        JsonObject heldAnimations = createObject("pose", this.animationNames.get("pose"));
        heldDescription.add("animations", heldAnimations);
        JsonArray heldAnimate = new JsonArray();
        heldAnimate.add("pose");
        for (BedrockHeldItemType type : BedrockHeldItemType.values()) {
            JavaModel.Transform correction = BedrockHeldItemTransforms.correction(type);
            JsonObject channels = new JsonObject();
            JsonObject z = createObject("position", VectorUtils.toJson(correction.translation()));
            z.add("rotation", VectorUtils.toJson(0, 0, correction.rotation().z));
            channels.add("held_z", z);
            channels.add("held_y", createObject("rotation", VectorUtils.toJson(0, correction.rotation().y, 0)));
            JsonObject x = createObject("rotation", VectorUtils.toJson(correction.rotation().x, 0, 0));
            x.add("scale", VectorUtils.toJson(correction.scale()));
            channels.add("held_x", x);
            String alias = "held_" + type.id();
            this.animation(alias, channels);
            heldAnimations.add(alias, this.animationNames.get(alias));
            heldAnimate.add(createObject(alias, new JsonPrimitive("v.ce_variant == " + type.id())));
        }
        heldDescription.add("scripts", BedrockDisplayInterpolation.scripts(heldAnimate));
        JsonArray heldControllers = new JsonArray();
        heldControllers.add(createObject("controller.render.default", new JsonPrimitive(VISIBLE)));
        heldDescription.add("render_controllers", heldControllers);
        ResourcePackUtils.writeBedrockJson(CLIENT_ENTITY, "minecraft:client_entity", createObject("description", heldDescription), this.root.resolve("entity/" + this.name + "_held.entity.json"));
        ResourcePackUtils.writeBedrockJson(ANIMATION, "animations", this.animations, this.root.resolve("animations/" + this.name + ".animation.json"));
        ResourcePackUtils.writeBedrockJson(RENDER_CONTROLLER, "render_controllers", this.controllers, this.root.resolve("render_controllers/" + this.name + ".json"));
    }

    private static JsonObject interpolatedVector(String channel, String group) {
        JsonArray values = new JsonArray(AXES.length);
        String prefix = "v.ce_" + group + "_" + (channel.equals("rotation") ? "r" : "");
        for (String axis : AXES) {
            values.add(prefix + axis);
        }
        return createObject(channel, values);
    }

    private static JsonObject propertyVector(String channel, String property) {
        JsonArray values = new JsonArray(AXES.length);
        for (String axis : AXES) {
            values.add("query.property('ce:" + property + "_" + axis + "')");
        }
        return createObject(channel, values);
    }

    private void animation(String alias, JsonObject bones) {
        String id = "animation." + this.name + "." + alias;
        JsonObject animation = createObject("bones", bones);
        animation.addProperty("loop", true);
        this.animationNames.addProperty(alias, id);
        this.animations.add(id, animation);
    }

    private static void addDyeScript(JsonObject scripts) {
        // 所有蒙版共用一个可见形状。隐藏和未染色时不匹配任何页，换色时才拆分 RGB。
        scripts.getAsJsonArray("initialize").add("v.ce_dye_r = -1; v.ce_dye_gb = 0;");
        String update = "t.red = q.property('" + DISPLAY_DYE + "_r'); "
                + DYED_SHAPE + " = (v.ce_hidden || t.red < 0) ? -1 : " + SHAPE_VARIABLE + "; "
                + DYED_SHAPE + " > 0 ? {"
                + "t.gb = q.property('" + DISPLAY_DYE + "_gb'); "
                + "(t.red != v.ce_dye_r || t.gb != v.ce_dye_gb) ? {"
                + "v.ce_dye_r = t.red; v.ce_dye_gb = t.gb; "
                + "v.ce_red = t.red / 255; v.ce_green = math.floor(t.gb / 256) / 255; v.ce_blue = math.mod(t.gb, 256) / 255; }; };";
        scripts.getAsJsonArray("pre_animation").add(update);
    }

    private static JsonObject displayColor(int shade) {
        JsonObject color = new JsonObject();
        // 基岩叠色比预染贴图亮，沿用实测亮度补偿。
        color.addProperty("r", "v.ce_red * " + (shade >> 16) + " / 255 * " + DYE_BRIGHTNESS);
        color.addProperty("g", "v.ce_green * " + (shade >> 8 & 255) + " / 255 * " + DYE_BRIGHTNESS);
        color.addProperty("b", "v.ce_blue * " + (shade & 255) + " / 255 * " + DYE_BRIGHTNESS);
        color.addProperty("a", 1);
        return color;
    }

    private record MaskKey(DisplayDyeMasks masks, int maxLayers) {
    }

    private record AtlasKey(List<DisplayDyeMasks> sources, int defaultColor, BedrockEntityDye dye) {
    }

    private record AtlasTextures(JsonArray base, List<JsonArray> baked, Int2ObjectMap<DisplayDyeMasks.Layer> masks) {
    }

    private record TextureFrames(TextureData data, int color) {
    }

    private record RenderPage(int start, int layer, int frames, int interval, String dyeCondition, int shade) {
        private static RenderPage of(int shape, int layer, int frames, int interval, String dyeCondition, int shade) {
            int pageSize = Math.clamp(256 / frames, 1, 64);
            return new RenderPage((shape - 1) / pageSize * pageSize + 1, layer, frames, interval, dyeCondition, shade);
        }
    }

    private record HeadLayer(int layer, Key model) {
    }

    private record Draw(String geometry, JsonArray frames) {
    }
}
