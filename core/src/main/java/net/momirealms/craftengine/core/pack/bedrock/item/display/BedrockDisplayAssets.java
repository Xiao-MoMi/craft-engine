package net.momirealms.craftengine.core.pack.bedrock.item.display;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import it.unimi.dsi.fastutil.ints.*;
import net.momirealms.craftengine.bedrock.BedrockHeldItemType;
import net.momirealms.craftengine.bedrock.BedrockTintSource;
import net.momirealms.craftengine.core.pack.bedrock.BedrockResourceException;
import net.momirealms.craftengine.core.pack.bedrock.item.display.DisplayDyeMasks.MaskKey;
import net.momirealms.craftengine.core.pack.bedrock.item.display.DisplayShapeLayout.Draw;
import net.momirealms.craftengine.core.pack.bedrock.item.display.DisplayShapeLayout.RenderPage;
import net.momirealms.craftengine.core.pack.bedrock.item.plan.ItemBindingRule;
import net.momirealms.craftengine.core.pack.bedrock.item.visual.BedrockItemGeometryBuilder;
import net.momirealms.craftengine.core.pack.bedrock.model.*;
import net.momirealms.craftengine.core.pack.bedrock.output.BedrockDisplayPartitions;
import net.momirealms.craftengine.core.pack.bedrock.output.BedrockItemAssets;
import net.momirealms.craftengine.core.pack.bedrock.texture.TextureAnimation;
import net.momirealms.craftengine.core.pack.bedrock.texture.TextureData;
import net.momirealms.craftengine.core.pack.bedrock.texture.TextureUsage;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.locale.TranslationManager;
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
import static net.momirealms.craftengine.core.pack.bedrock.item.display.DisplayControllers.*;
import static net.momirealms.craftengine.core.util.GsonHelper.createObject;

final class BedrockDisplayAssets {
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
    private final Int2IntMap tintSources = new Int2IntLinkedOpenHashMap();
    private final JsonObject geometryNames = new JsonObject();
    private final JsonObject animations = new JsonObject();
    private final JsonObject animationNames = new JsonObject();
    private final JsonArray animate = new JsonArray();
    private final JsonObject controllers = new JsonObject();
    private final JsonArray activeControllers = new JsonArray();
    private final Map<JsonArray, Integer> appearances = new LinkedHashMap<>();
    private final Map<List<BedrockItemDisplayGenerator.Part>, Integer> undyedShapes = new HashMap<>();
    private final Map<TextureFrames, JsonArray> frames = new HashMap<>();
    private final Map<MaskKey, Int2ObjectMap<DisplayDyeMasks.Layer>> dyeMasks = new HashMap<>();
    private final Map<AtlasKey, AtlasTextures> dyeAtlases = new HashMap<>();
    private final Map<RenderPage, Map<Integer, Draw>> pages = new LinkedHashMap<>();
    private final Int2ObjectMap<JsonObject> localAnimations = new Int2ObjectOpenHashMap<>();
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

    int appearance(JsonArray pose) {
        return this.appearances.computeIfAbsent(pose, ignored -> this.appearances.size() + 1);
    }

    JsonArray takeAppearances() {
        JsonArray result = new JsonArray(this.appearances.size() + 1);
        result.add(new JsonArray());
        for (JsonArray pose : this.appearances.keySet()) {
            result.add(pose);
        }
        // 分片排序会原地修改姿态中的形状编号，之后不能再把姿态当作哈希键。
        this.appearances.clear();
        return result;
    }

    int add(List<BedrockItemDisplayGenerator.Part> parts, TextureUsage textureUsage, BedrockEntityDye dye) throws IOException {
        if (parts.isEmpty()) {
            // shape 0 会显示原物品；显式 empty 需要一个没有绘制控制器的独立 shape。
            return this.undyedShapes.computeIfAbsent(parts, ignored -> ++this.shapes);
        }
        if (textureUsage == TextureUsage.ITEM) {
            Integer existing = this.undyedShapes.get(parts);
            if (existing != null) {
                return existing;
            }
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
            this.tintSources.put(shape, mesh.tintSource());
        }
        JsonObject channels = new JsonObject();
        boolean dyeable = false;
        for (int layer = 0; layer < materials.size(); layer++) {
            BedrockItemGeometry.Material material = materials.get(layer);
            dyeable |= material.dyeColor() != null;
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
                        this.headLayers.put(shape, new HeadLayer(layer, this.headLayers.size() + 1));
                        head = false;
                    }
                    addPart(bones, modelRoot, channels, i, parts.get(i), cubes, partGeometry.transformation());
                }
            }
            this.writeGeometry(alias, bones, null);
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
                    this.addDyeMasks(
                            shape,
                            layer,
                            alias,
                            material.data(),
                            bones,
                            dye,
                            prepared
                    );
                }
            }
        }
        if (!channels.isEmpty()) {
            this.localAnimations.put(shape, channels);
        }
        // 只按实际使用的材质判断。模型可以声明染色源，但所有可见面都不使用它。
        if (textureUsage == TextureUsage.ITEM && !dyeable) {
            this.undyedShapes.put(parts, shape);
        }
        return shape;
    }

    private void writeGeometry(String alias, JsonArray bones, @Nullable DisplayDyeMasks.Crop crop) throws IOException {
        JsonObject description = new JsonObject();
        description.addProperty("identifier", "geometry." + this.name + "." + alias);
        description.addProperty("texture_width", crop == null ? 16 : crop.width());
        description.addProperty("texture_height", crop == null ? 16 : crop.height());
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

    private void addDyeMasks(
            int shape,
            int layer,
            String alias,
            TextureData data,
            JsonArray bones,
            BedrockEntityDye dye,
            @Nullable DisplayDyeAtlas.Layer prepared
    ) throws IOException {
        MaskKey key = DisplayDyeMasks.displayKey(data, bones, dye.maxLayers(), prepared == null ? null : prepared.masks());
        Int2ObjectMap<DisplayDyeMasks.Layer> masks = this.dyeMasks.get(key);
        if (masks == null) {
            DisplayDyeMasks.Output output = new DisplayDyeMasks.Output("m" + this.dyeMasks.size(), this.texturePrefix, this.textures, this.root);
            masks = key.write(output, prepared == null ? null : prepared.palette());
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
                this.writeGeometry(geometry, filtered, mask.crop());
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

    private void writeControllers(DisplayShapeLayout layout, BedrockDisplayPartitions partitions, JsonArray appearances) {
        DisplayControllerPlan plan = new DisplayControllerPlan(appearances);
        partitions.renderer(plan);
        for (DisplayShapeLayout.Batch batch : layout.batches()) {
            this.hasDyeMasks |= batch.page().shade() >= 0;
            String id = "controller.render." + this.name + ".p" + this.controllers.size();
            plan.register(id, batch);
            partitions.controller(batch.draws().sequencedKeySet());
            DisplayControllers.writeController(
                    batch.page(),
                    batch.draws(),
                    id,
                    this.controllers,
                    this.activeControllers,
                    false
            );
        }
    }

    private void writeHeadDisplay(JsonObject displays, JsonObject materials, DisplayShapeLayout layout) throws IOException {
        JsonObject textures = new JsonObject();
        JsonObject geometry = new JsonObject();
        JsonArray active = new JsonArray();
        JsonObject fixed = new JsonObject();
        JsonObject heads = new JsonObject();
        Map<HeadPage, SequencedMap<Integer, Draw>> pages = new LinkedHashMap<>();
        boolean dyed = false;
        // 头颅载体的形状从 1 连续编号，避免稀疏的原形状 ID 把同一份皮肤数组分散到多个控制器。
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
                boolean dynamic = head.layer() == page.layer();
                HeadPage key = new HeadPage(page.at(head.index(), page.layer()), dynamic);
                pages.computeIfAbsent(key, ignored -> new TreeMap<>()).put(head.index(), value);
                for (JsonElement frame : value.frames()) {
                    String name = frame.getAsString().substring("Texture.".length());
                    textures.add(dynamic ? "h0" : name, this.textures.get(name));
                }
            }
        }
        // 不同原始页可能合入同一页。按真实材质层稳定排序，保留边框与头颅的绘制顺序。
        List<Map.Entry<HeadPage, SequencedMap<Integer, Draw>>> ordered = new ArrayList<>(pages.entrySet());
        ordered.sort(Comparator.comparingInt(entry -> entry.getKey().page().layer()));
        for (Map.Entry<HeadPage, SequencedMap<Integer, Draw>> entry : ordered) {
            HeadPage key = entry.getKey();
            dyed |= key.page().shade() >= 0;
            JsonObject controllers = key.dynamic() ? heads : fixed;
            String prefix = key.dynamic() ? "controller.render.ce_display_head.p" : "controller.render.item_display.head.p";
            DisplayControllers.writeController(
                    key.page(),
                    entry.getValue(),
                    prefix + controllers.size(),
                    controllers,
                    active,
                    key.dynamic()
            );
        }
        JsonArray shapes = new JsonArray(this.headLayers.size());
        for (int shape : this.headLayers.keySet()) {
            shapes.add(layout.indices()[shape]);
        }
        JsonObject animations = new JsonObject();
        JsonArray animate = new JsonArray();
        IntArrayList indices = new IntArrayList();
        for (IntList group : layout.animationGroups()) {
            indices.clear();
            for (int i = 0; i < group.size(); i++) {
                HeadLayer head = this.headLayers.get(group.getInt(i));
                if (head != null) {
                    indices.add(head.index());
                }
            }
            if (!indices.isEmpty()) {
                indices.sort(IntComparators.NATURAL_COMPARATOR);
                String alias = "s" + group.getInt(0);
                animations.add(alias, this.animationNames.get(alias));
                animate.add(createObject(alias, new JsonPrimitive(animationCondition(indices))));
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

    static JsonObject displayScripts(JsonArray animate, boolean dyed) {
        JsonObject scripts = BedrockDisplayInterpolation.scripts(animate);
        scripts.getAsJsonArray("pre_animation").add(SHAPE_VARIABLE + " = q.property('ce:shape'); " + VISIBLE_SHAPE + " = v.ce_hidden ? -1 : " + SHAPE_VARIABLE + ";");
        if (dyed) {
            addDyeScript(scripts);
        }
        return scripts;
    }

    private static String animationCondition(IntList indices) {
        StringJoiner condition = new StringJoiner(" || ");
        for (int i = 0; i < indices.size();) {
            int first = indices.getInt(i++);
            int last = first;
            while (i < indices.size() && indices.getInt(i) == last + 1) {
                last++;
                i++;
            }
            condition.add(shapeRange(SHAPE_VARIABLE, first, last, true));
        }
        return condition.toString();
    }

    private void writeLocalAnimations(DisplayShapeLayout layout, BedrockDisplayPartitions partitions) {
        IntArrayList indices = new IntArrayList();
        for (IntList group : layout.animationGroups()) {
            int shape = group.getInt(0);
            String alias = "s" + shape;
            this.animation(alias, this.localAnimations.get(shape));
            indices.clear();
            for (int i = 0; i < group.size(); i++) {
                indices.add(layout.indices()[group.getInt(i)]);
            }
            partitions.localAnimation(alias, indices);
            this.animate.add(createObject(alias, new JsonPrimitive(animationCondition(indices))));
        }
    }

    private void remapShapes(JsonObject displays, JsonArray appearances, int[] indices) {
        for (int i = 1; i < appearances.size(); i++) {
            JsonArray pose = appearances.get(i).getAsJsonArray();
            int shape = pose.get(0).getAsInt();
            if (indices[shape] != shape) {
                pose.set(0, new JsonPrimitive(indices[shape]));
            }
        }
        if (!this.tintSources.isEmpty()) {
            JsonObject colors = new JsonObject();
            for (Int2IntMap.Entry entry : this.tintSources.int2IntEntrySet()) {
                colors.addProperty(Integer.toString(indices[entry.getIntKey()]), entry.getIntValue());
            }
            displays.add("custom_model_data_colors", colors);
        }
    }

    void finish(JsonObject displays, JsonArray appearances, BedrockDisplayPartitions partitions) throws IOException {
        this.dyeMasks.clear();
        this.dyeAtlases.clear();
        this.frames.clear();
        this.undyedShapes.clear();
        DisplayShapeLayout layout = DisplayShapeLayout.build(this.shapes, this.pages, this.localAnimations);
        this.remapShapes(displays, appearances, layout.indices());
        this.writeLocalAnimations(layout, partitions);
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
        partitions.layout(this.shapes, Config.bedrockDisplayMaxShapesPerEntity());
        this.writeControllers(layout, partitions, appearances);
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
        this.activeControllers.add(createObject(heldController, new JsonPrimitive(VISIBLE_SHAPE + " == 0")));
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
            this.writeHeadDisplay(displays, materials, layout);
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
                + DYED_SHAPE + " = t.red < 0 ? -1 : " + VISIBLE_SHAPE + "; "
                + DYED_SHAPE + " > 0 ? {"
                + "t.gb = q.property('" + DISPLAY_DYE + "_gb'); "
                + "(t.red != v.ce_dye_r || t.gb != v.ce_dye_gb) ? {"
                + "v.ce_dye_r = t.red; v.ce_dye_gb = t.gb; "
                + "v.ce_red = t.red / 255; v.ce_green = math.floor(t.gb / 256) / 255; v.ce_blue = math.mod(t.gb, 256) / 255; }; };";
        scripts.getAsJsonArray("pre_animation").add(update);
    }

    private record AtlasKey(List<DisplayDyeMasks> sources, int defaultColor, BedrockEntityDye dye) {
    }

    private record AtlasTextures(JsonArray base, List<JsonArray> baked, Int2ObjectMap<DisplayDyeMasks.Layer> masks) {
    }

    private record TextureFrames(TextureData data, int color) {
    }

    private record HeadLayer(int layer, int index) {
    }

    private record HeadPage(RenderPage page, boolean dynamic) {
    }
}
