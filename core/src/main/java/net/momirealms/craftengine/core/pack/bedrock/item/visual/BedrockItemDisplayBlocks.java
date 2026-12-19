package net.momirealms.craftengine.core.pack.bedrock.item.visual;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.core.pack.bedrock.BedrockFormatVersions;
import net.momirealms.craftengine.core.pack.bedrock.BedrockResourceException;
import net.momirealms.craftengine.core.pack.bedrock.block.BedrockBlockDefinitions;
import net.momirealms.craftengine.core.pack.bedrock.item.plan.ItemBindingRule;
import net.momirealms.craftengine.core.pack.bedrock.item.plan.ItemRenderTarget;
import net.momirealms.craftengine.core.pack.bedrock.model.*;
import net.momirealms.craftengine.core.pack.bedrock.model.BedrockGeneratedGeometry.EdgeMerging;
import net.momirealms.craftengine.core.pack.bedrock.model.JavaModel.Texture;
import net.momirealms.craftengine.core.pack.bedrock.output.BedrockItemAssets;
import net.momirealms.craftengine.core.pack.bedrock.texture.BedrockTerrainAtlas;
import net.momirealms.craftengine.core.pack.bedrock.texture.JavaPackTextureSource;
import net.momirealms.craftengine.core.pack.bedrock.texture.TextureData;
import net.momirealms.craftengine.core.pack.bedrock.texture.TextureUsage;
import net.momirealms.craftengine.core.pack.model.generation.display.DisplayPosition;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.ResourcePackUtils;
import net.momirealms.craftengine.core.util.VectorUtils;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

import static net.momirealms.craftengine.core.pack.bedrock.texture.JavaPackTextureSource.WHITE;

public final class BedrockItemDisplayBlocks implements AutoCloseable {
    private final BedrockTerrainAtlas atlas;
    private final BedrockBlockDefinitions blockDefinitions;
    private final Map<BedrockItemGeometry.Material, String> textureTiles = new HashMap<>();
    private final List<BedrockItemGeometry.Material> pendingTiles = new ArrayList<>();
    private final List<List<Geometry>> pendingAppearances = new ArrayList<>();
    private final List<AddedTransform> pendingTransforms = new ArrayList<>();
    private final BedrockAffineFaces affineFaces = new BedrockAffineFaces();
    private final Map<Integer, List<Shape>> shapes = new LinkedHashMap<>();
    private final LinkedHashMap<GeneratedPart, StoredShape> generatedParts = new LinkedHashMap<>(16, 0.75f, true);
    private final BedrockCompositeParts composites = new BedrockCompositeParts();
    private final BedrockItemAssets assets;
    private BedrockDisplayCubes storedCubes;

    public BedrockItemDisplayBlocks(BedrockTerrainAtlas atlas, BedrockBlockDefinitions blockDefinitions) {
        this(atlas, blockDefinitions, null);
    }

    public BedrockItemDisplayBlocks(BedrockTerrainAtlas atlas, BedrockBlockDefinitions blockDefinitions, BedrockItemAssets assets) {
        this.assets = assets;
        this.atlas = atlas;
        this.blockDefinitions = blockDefinitions;
    }

    public DisplayBlock write(Key item, List<ItemBindingRule> models, JavaModelResolver resolver, JavaPackTextureSource textures, Path root) throws IOException {
        return this.write(item, models, resolver, textures, root, null);
    }

    public DisplayBlock write(Key item, List<ItemBindingRule> models, JavaModelResolver resolver, JavaPackTextureSource textures, Path root, DisplayPosition view) throws IOException {
        String name = item.namespace() + '/' + item.value();
        Map<TextureKey, BedrockElementGeometry.Material> bindings = new LinkedHashMap<>();
        Map<String, BedrockItemGeometry.Material> images = new LinkedHashMap<>();
        JsonArray cubes = new JsonArray();
        List<JsonArray> parts = new ArrayList<>(models.size());
        List<BedrockCompositeParts.Piece> composite = null;
        JavaModel displayModel = null;
        GeneratedPart generatedPart = null;
        for (ItemBindingRule rule : models) {
            ItemRenderTarget.Model target = (ItemRenderTarget.Model) rule.target();
            JavaModel model = target.resolve(resolver);
            if (displayModel == null) {
                displayModel = model;
                if (view != null) {
                    JavaModel.Transform display = model.display().getOrDefault(view, JavaModel.Transform.IDENTITY);
                    Vector3f scale = display.scale();
                    if (scale.x <= 0 || scale.y <= 0 || scale.z <= 0) {
                        Map<DisplayPosition, JavaModel.Transform> displays = new EnumMap<>(DisplayPosition.class);
                        displays.putAll(model.display());
                        // 零缩放不能求逆；有符号缩放也不写入方块 display，统一烘焙到部件里。
                        displays.put(view, new JavaModel.Transform(display.rotation(), display.translation(), new Vector3f(1)));
                        displayModel = new JavaModel(model.id(), model.kind(), model.textures(), model.elements(), displays, model.guiLight());
                    }
                }
            }
            Matrix4fc transformation = BedrockModelTransform.compose(rule.transformations());
            if (view != null) {
                JavaModel.Transform reference = displayModel.display().getOrDefault(view, JavaModel.Transform.IDENTITY);
                JavaModel.Transform display = model.display().getOrDefault(view, JavaModel.Transform.IDENTITY);
                if (!reference.equals(display)) {
                    // 提取首部件的公共 display，其余部件只烘焙相对变换，便于不同场景复用几何。
                    transformation = new Matrix4f(BedrockModelTransform.relativeDisplay(reference, display)).mul(transformation);
                }
            }
            BedrockModelTransform.validate(transformation);
            JsonArray part;
            if (model.kind() == JavaModel.GeometryKind.GENERATED) {
                part = new JsonArray();
                List<Texture> layers = resolver.resolveLayers(model);
                // 复合模型最后会整体适配尺寸，变换或缩放前保留原边缘面的坐标。
                boolean identity = BedrockModelTransform.isIdentity(transformation);
                boolean mergeEdges = models.size() == 1 && identity;
                List<GeneratedLayer> inputs = this.assets != null && identity && BedrockModelTransform.canBakeCubes(transformation) ? new ArrayList<>(layers.size()) : null;
                for (int layer = 0; layer < layers.size(); layer++) {
                    int color = layer < target.tints().size() ? textures.resolveTint(target.tints().get(layer)) : WHITE;
                    BedrockElementGeometry.Material material = bindTexture(new TextureKey(layers.get(layer), color), bindings, images, textures);
                    TextureData data = images.get(material.name()).data();
                    int size = Math.max(data.image().getWidth(), data.image().getHeight());
                    if (inputs == null) {
                        textures.addGeneratedLayer(part, data, material.name(), layer, size, size, mergeEdges ? EdgeMerging.SOLID_TEXTURE : EdgeMerging.NONE);
                    } else {
                        inputs.add(new GeneratedLayer(textures.outline(data), material.name(), size));
                    }
                }
                if (inputs != null) {
                    if (models.size() > 1) {
                        if (composite == null) {
                            composite = new ArrayList<>(models.size());
                            for (JsonArray previous : parts) {
                                composite.add(new BedrockCompositeParts.Piece(previous));
                            }
                        }
                        composite.add(new BedrockCompositeParts.Piece(inputs));
                        continue;
                    }
                    // 置物架的垂直中心取决于姿态，只有相同姿态才能复用已计算的 fixed 变换。
                    JavaModel.Transform shelf = view == DisplayPosition.ON_SHELF ? displayModel.display().getOrDefault(view, JavaModel.Transform.IDENTITY) : null;
                    generatedPart = new GeneratedPart(inputs, shelf);
                    StoredShape stored = this.generatedParts.get(generatedPart);
                    if (stored != null) {
                        JsonObject transforms;
                        if (shelf != null) {
                            transforms = new JsonObject();
                            transforms.add("fixed", stored.shelfTransform());
                        } else {
                            transforms = this.displayTransforms(displayModel, cubes, null, 1, view);
                        }
                        return this.registerAppearance(item, cubes, stored.shape(), transforms, this.writeMaterials(name, images, root), root);
                    }
                    for (int layer = 0; layer < inputs.size(); layer++) {
                        GeneratedLayer input = inputs.get(layer);
                        textures.addGeneratedLayer(part, images.get(input.material()).data(), input.material(), layer, input.size(), input.size(), EdgeMerging.SOLID_TEXTURE);
                    }
                }
            } else if (model.kind() == JavaModel.GeometryKind.ELEMENTS) {
                Map<JavaModel.Face, BedrockElementGeometry.Material> faces = new LinkedHashMap<>();
                for (JavaModel.Element element : model.elements()) {
                    for (JavaModel.Face face : element.faces().values()) {
                        int color = face.tintIndex() >= 0 && face.tintIndex() < target.tints().size() ? textures.resolveTint(target.tints().get(face.tintIndex())) : WHITE;
                        faces.put(face, bindTexture(new TextureKey(face.texture(), color), bindings, images, textures));
                    }
                }
                part = BedrockElementGeometry.convert(model, faces);
            } else {
                throw new BedrockResourceException("resource_pack.bedrock.reason.geometry", model.id().asString());
            }
            JsonArray transformed = this.affineFaces.transform(part, transformation, images);
            if (composite != null) {
                composite.add(new BedrockCompositeParts.Piece(transformed));
            } else {
                parts.add(transformed);
                cubes.addAll(transformed);
            }
        }
        // 合并后统一缩小，避免各子模型分别适配尺寸而改变相对位置。
        float geometryScale = composite == null ? BedrockElementGeometry.fit(cubes).scale() : this.composites.fit(composite, textures, images);
        JsonObject transforms = displayModel == null ? new JsonObject() : this.displayTransforms(displayModel, cubes, composite, geometryScale, view);
        Map<String, String> materials = this.writeMaterials(name, images, root);
        Shape shape;
        if (composite == null) {
            shape = this.findShape(name, cubes, parts, root);
        } else {
            List<BedrockDisplayCubes.Part> stored = this.composites.store(composite, this.storage(root));
            int hash = 1;
            for (BedrockDisplayCubes.Part part : stored) {
                hash = part.appendHash(hash);
            }
            shape = this.findShape(name, null, hash, stored, root);
        }
        DisplayBlock display = this.registerAppearance(item, cubes, shape, transforms, materials, root);
        if (generatedPart != null && geometryScale == 1) {
            this.generatedParts.put(generatedPart, new StoredShape(shape, generatedPart.shelf() == null ? null : transforms.getAsJsonObject("fixed")));
            if (this.generatedParts.size() > 256) {
                this.generatedParts.pollFirstEntry();
            }
        }
        return display;
    }

    private Map<String, String> writeMaterials(String name, Map<String, BedrockItemGeometry.Material> images, Path root) throws IOException {
        Map<String, String> materials = new LinkedHashMap<>();
        for (BedrockItemGeometry.Material material : images.values()) {
            if (material.data().animation() != null && !this.textureTiles.containsKey(material)) {
                this.atlas.validate(material.data(), name);
            }
        }
        int index = 0;
        for (Map.Entry<String, BedrockItemGeometry.Material> entry : images.entrySet()) {
            String tile = this.textureTiles.get(entry.getValue());
            if (tile == null) {
                tile = name + "/layer_" + index;
                if (this.assets == null) {
                    this.atlas.write(entry.getValue().data(), entry.getValue().color(), tile, root);
                } else {
                    this.pendingTiles.add(entry.getValue());
                }
                this.textureTiles.put(entry.getValue(), tile);
            }
            materials.put(entry.getKey(), tile);
            index++;
        }
        return materials;
    }

    public void commitItem(Path root) throws IOException {
        // 所有变体都可用后再写图集，防止跳过的变体占用后续物品的贴图名。
        for (BedrockItemGeometry.Material material : this.pendingTiles) {
            this.atlas.write(material.data(), material.color(), this.textureTiles.get(material), root);
        }
        this.clearPending();
    }

    public void discardItem() {
        for (BedrockItemGeometry.Material material : this.pendingTiles) {
            this.textureTiles.remove(material);
        }
        for (List<Geometry> appearances : this.pendingAppearances) {
            appearances.removeLast();
        }
        for (AddedTransform transform : this.pendingTransforms) {
            transform.transforms().remove(transform.name());
        }
        this.clearPending();
    }

    private void clearPending() {
        this.pendingTiles.clear();
        this.pendingAppearances.clear();
        this.pendingTransforms.clear();
    }

    private record AddedTransform(JsonObject transforms, String name) {
    }

    private static BedrockElementGeometry.Material bindTexture(TextureKey key,
                                                               Map<TextureKey, BedrockElementGeometry.Material> bindings,
                                                               Map<String, BedrockItemGeometry.Material> images,
                                                               JavaPackTextureSource textures) throws IOException {
        BedrockElementGeometry.Material material = bindings.get(key);
        if (material == null) {
            TextureData data = textures.read(key.texture(), TextureUsage.ITEM);
            int width = data.image().getWidth();
            int height = data.image().getHeight();
            float size = Math.max(width, height);
            material = new BedrockElementGeometry.Material("layer" + bindings.size(), width / size, height / size);
            bindings.put(key, material);
            images.put(material.name(), new BedrockItemGeometry.Material(data, key.color()));
        }
        return material;
    }

    DisplayBlock writeGeometry(Key item, JsonArray cubes, JsonObject transforms, Map<String, String> materials, Path root) throws IOException {
        Shape shape = this.findShape(item.namespace() + '/' + item.value(), cubes, List.of(cubes), root);
        return this.registerAppearance(item, cubes, shape, transforms, materials, root);
    }

    private Shape findShape(String name, JsonArray cubes, List<JsonArray> layers, Path root) throws IOException {
        // fit 可能整体缩放几何。只登记缩放、变换及材质槽均已确定的部件，组合保留原来的层顺序。
        List<BedrockDisplayCubes.Part> parts = List.of();
        if (this.assets != null) {
            parts = this.storage(root).store(layers);
        }
        return this.findShape(name, cubes, cubes.hashCode(), parts, root);
    }

    private BedrockDisplayCubes storage(Path root) throws IOException {
        if (this.storedCubes == null) {
            this.storedCubes = new BedrockDisplayCubes(root);
        }
        return this.storedCubes;
    }

    private Shape findShape(String name, @Nullable JsonArray cubes, int hash, List<BedrockDisplayCubes.Part> parts, Path root) throws IOException {
        List<Shape> candidates = this.shapes.computeIfAbsent(hash, ignored -> new ArrayList<>(1));
        Shape shape = null;
        for (Shape candidate : candidates) {
            if (this.assets != null && candidate.parts().equals(parts)) {
                return candidate;
            }
            if (cubes == null) {
                cubes = this.storedCubes.read(parts);
            }
            if (GsonHelper.equalsSerialized(cubes, this.readCubes(candidate))) {
                shape = candidate;
                break;
            }
        }
        if (shape == null) {
            Path path = this.assets == null ? root.resolve("models/blocks/" + name + ".geo.json") : null;
            shape = new Shape(path, parts, new LinkedHashMap<>());
            candidates.add(shape);
        }
        return shape;
    }

    private DisplayBlock registerAppearance(Key item, JsonArray cubes, Shape shape, JsonObject transforms, Map<String, String> materials, Path root) throws IOException {
        List<Geometry> appearances = shape.byMaterials().computeIfAbsent(materials, ignored -> new ArrayList<>(1));
        for (Geometry candidate : appearances) {
            if (compatibleTransforms(candidate.transforms(), transforms)) {
                boolean changed = false;
                for (Map.Entry<String, JsonElement> entry : transforms.entrySet()) {
                    if (!candidate.transforms().has(entry.getKey())) {
                        candidate.transforms().add(entry.getKey(), entry.getValue());
                        if (this.assets != null) {
                            this.pendingTransforms.add(new AddedTransform(candidate.transforms(), entry.getKey()));
                        }
                        changed = true;
                    }
                }
                if (changed && this.assets == null) {
                    writeGeometryFile(root, candidate.display(), cubes, candidate.transforms());
                }
                return candidate.display();
            }
        }
        String identifier = "geometry." + ResourcePackUtils.bedrockResourceIdentifier(item) + ".block";
        String name = item.namespace() + '/' + item.value();
        DisplayBlock display = new DisplayBlock(name, identifier, materials);
        if (this.assets == null) {
            this.blockDefinitions.identifiers().claimDefinition(identifier, item);
            writeGeometryFile(root, display, cubes, transforms);
            this.blockDefinitions.register(name, "wood", item);
        }
        appearances.add(new Geometry(display, transforms, item));
        if (this.assets != null) {
            this.pendingAppearances.add(appearances);
        }

        return display;
    }

    private static boolean compatibleTransforms(JsonObject first, JsonObject second) {
        for (Map.Entry<String, JsonElement> entry : second.entrySet()) {
            JsonElement existing = first.get(entry.getKey());
            if (existing != null && !existing.equals(entry.getValue())) {
                return false;
            }
        }
        return true;
    }

    private JsonArray readCubes(Shape shape) throws IOException {
        if (this.storedCubes != null) {
            return this.storedCubes.read(shape.parts());
        }
        JsonElement file = GsonHelper.readJsonFromFile(shape.path());
        JsonObject geometry = file.getAsJsonObject().getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        return geometry.getAsJsonArray("bones").get(0).getAsJsonObject().getAsJsonArray("cubes");
    }

    public Map<String, String> finish() throws IOException {
        if (this.assets == null) {
            return Map.of();
        }
        Map<String, String> aliases = new HashMap<>();
        for (List<Shape> shapes : this.shapes.values()) {
            for (Shape shape : shapes) {
                JsonArray cubes = null;
                // 不同材质的方块仍分别注册。所有场景的姿态定稿后，可共同引用相同的几何定义。
                Map<JsonObject, String> poses = new HashMap<>();
                for (List<Geometry> appearances : shape.byMaterials().values()) {
                    for (Geometry appearance : appearances) {
                        String name = appearance.display().name();
                        this.blockDefinitions.register(name, "wood", appearance.item());
                        String id = appearance.display().geometry();
                        String shared = poses.get(appearance.transforms());
                        if (shared == null) {
                            this.assets.identifiers().claimDefinition(id, appearance.item());
                            if (cubes == null) {
                                cubes = this.readCubes(shape);
                            }
                            this.assets.writeBlockGeometry(id, geometry(id, cubes, appearance.transforms()));
                            shared = id;
                            poses.put(appearance.transforms(), id);
                        }
                        if (!shared.equals(id) && !shared.equals(aliases.get(id))) {
                            this.assets.identifiers().claimDefinition(id, appearance.item());
                            aliases.put(id, shared);
                        }
                    }
                }
            }
        }
        return aliases;
    }

    @Override
    public void close() throws IOException {
        if (this.storedCubes != null) {
            this.storedCubes.close();
        }
    }

    private static void writeGeometryFile(Path root, DisplayBlock display, JsonArray cubes, JsonObject transforms) throws IOException {
        JsonArray geometries = new JsonArray(1);
        geometries.add(geometry(display.geometry(), cubes, transforms));
        ResourcePackUtils.writeBedrockJson(BedrockFormatVersions.GEOMETRY, "minecraft:geometry", geometries,
                root.resolve("models/blocks/" + display.name() + ".geo.json"));
    }

    private static JsonObject geometry(String identifier, JsonArray cubes, JsonObject transforms) {
        // 几何描述
        JsonObject description = new JsonObject();
        description.addProperty("identifier", identifier); // 供方块引用的几何 ID
        description.addProperty("texture_width", 16); // U 坐标尺度，不是实际贴图宽度
        description.addProperty("texture_height", 16); // V 坐标尺度，不是实际贴图高度

        // 承载全部方块面的根骨骼
        JsonObject bone = new JsonObject();
        bone.addProperty("name", "root"); // 根骨骼名称
        bone.add("pivot", VectorUtils.toJson(0, 8, 0)); // 骨骼旋转支点
        bone.add("cubes", cubes); // 挂载生成的几何元素
        JsonArray bones = new JsonArray(); // 骨骼列表
        bones.add(bone); // 加入根骨骼

        // 单个几何定义
        JsonObject geometry = new JsonObject();
        geometry.add("description", description); // 写入标识和 UV 尺度
        geometry.add("bones", bones); // 写入骨骼和几何元素
        geometry.add("item_display_transforms", transforms); // 背包、手持、掉落等显示变换

        return geometry;
    }

    private JsonObject displayTransforms(JavaModel model, JsonArray cubes, @Nullable List<BedrockCompositeParts.Piece> composite, float geometryScale, DisplayPosition view) throws IOException {
        JsonObject transforms = new JsonObject();
        for (DisplayPosition position : DisplayPosition.values()) {
            if (view == null ? position == DisplayPosition.ON_SHELF : position != view) {
                continue;
            }
            JavaModel.Transform transform = model.display().getOrDefault(position, JavaModel.Transform.IDENTITY);
            // 几何为满足基岩边界已整体缩小，这里抵消该缩放，恢复 Java display 期望的显示尺寸
            Vector3f scale = new Vector3f(transform.scale()).div(geometryScale);
            Vector3f rotation = transform.rotation();
            Vector3f translation = transform.translation();
            if (position == DisplayPosition.ON_SHELF) {
                // Java 置物架按最终整组包围盒垂直居中，且其外层缩放是基岩 fixed 路径的一半
                Vector3f radians = new Vector3f(rotation).mul((float) (Math.PI / 180));
                Matrix4f displayMatrix = new Matrix4f().translation(translation)
                        .rotateXYZ(radians.x, radians.y, radians.z).scale(scale).translate(-8, -8, -8);
                float centerY = 0;
                Vector3f minimum = new Vector3f(Float.POSITIVE_INFINITY);
                Vector3f maximum = new Vector3f(Float.NEGATIVE_INFINITY);
                if (composite == null) {
                    BedrockElementGeometry.bounds(cubes, minimum, maximum, displayMatrix);
                } else {
                    for (BedrockCompositeParts.Piece piece : composite) {
                        piece.shelfBounds(minimum, maximum, displayMatrix, this.storedCubes);
                    }
                }
                if (minimum.y <= maximum.y) {
                    centerY = (minimum.y + maximum.y) * 0.5f;
                }
                // 几何已转换为基岩坐标；补偿置物架朝向时，要连同公共 display 一起变换
                rotation = BedrockModelTransform.rotationAngles(new Matrix3d().rotationY(Math.PI)
                        .scale(-1, 1, 1).rotateXYZ(radians.x, radians.y, radians.z).scale(-1, 1, 1));
                translation = new Vector3f(translation.x, translation.y - centerY, -translation.z).mul(0.5f);
                scale.mul(0.5f);
            }
            if (scale.x < 0 || scale.y < 0 || scale.z < 0 || scale.x > 4 || scale.y > 4 || scale.z > 4) {
                throw new BedrockResourceException("resource_pack.bedrock.reason.display_scale", position.name(), scale.toString());
            }
            JsonObject display = new JsonObject();
            display.add("rotation", VectorUtils.toJson(rotation));
            display.add("translation", VectorUtils.toJson(translation));
            display.add("scale", VectorUtils.toJson(scale));
            display.add("rotation_pivot", VectorUtils.toJson(0, 0, 0));
            display.add("scale_pivot", VectorUtils.toJson(0, 0, 0));
            if (position == DisplayPosition.GUI) {
                display.addProperty("fit_to_frame", false);
            }
            // 1.21.0 几何格式中置物架继承 fixed；独立外观可以使用该槽位，不会覆盖主物品的展示框姿态
            transforms.add(position == DisplayPosition.ON_SHELF ? "fixed" : position.name().toLowerCase(Locale.ROOT), display);
        }
        return transforms;
    }

    private record TextureKey(Texture texture, int color) {
    }

    record GeneratedLayer(BedrockGeneratedGeometry.Outline outline, String material, int size) {
    }

    private record GeneratedPart(List<GeneratedLayer> layers, @Nullable JavaModel.Transform shelf) {
        private GeneratedPart {
            if (shelf != null) {
                shelf = new JavaModel.Transform(new Vector3f(shelf.rotation()), new Vector3f(shelf.translation()), new Vector3f(shelf.scale()));
            }
        }
    }

    private record StoredShape(Shape shape, @Nullable JsonObject shelfTransform) {
    }

    private record Shape(Path path, List<BedrockDisplayCubes.Part> parts, Map<Map<String, String>, List<Geometry>> byMaterials) {
    }

    private record Geometry(DisplayBlock display, JsonObject transforms, Key item) {
    }

    public record DisplayBlock(String name, String geometry, Map<String, String> materials) {
    }
}
