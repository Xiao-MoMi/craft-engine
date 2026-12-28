package net.momirealms.craftengine.core.pack.equipment3d;

import com.google.gson.JsonIOException;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonSyntaxException;
import net.momirealms.craftengine.core.entity.EquipmentSlot;
import net.momirealms.craftengine.core.item.equipment.ComponentBasedEquipment;
import net.momirealms.craftengine.core.item.equipment.ComponentBasedEquipment.Layer;
import net.momirealms.craftengine.core.item.equipment.EquipmentLayerType;
import net.momirealms.craftengine.core.item.equipment.ModelBasedEquipment;
import net.momirealms.craftengine.core.pack.mcmeta.Overlay;
import net.momirealms.craftengine.core.pack.revision.Revision;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.locale.TranslationManager;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.MinecraftVersion;
import net.momirealms.craftengine.core.util.ResourcePackUtils;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Function;

public final class Equipment3DPackGenerator {
    private static final List<MinecraftVersion> LAYER_VERSIONS = List.of(MinecraftVersion.V1_21_6, MinecraftVersion.V1_21_11, MinecraftVersion.V26_1);
    private static final Layer.DyeableData DYEABLE = new Layer.DyeableData(-1);
    private final Path root;
    private final MinecraftVersion maximum;
    private final Equipment3DOptions options;
    private final Function<String, String> overlayName;
    private final Map<MinecraftVersion, Overlay> overlays = new TreeMap<>();
    private final Equipment3DShaders.Features features = new Equipment3DShaders.Features();

    public Equipment3DPackGenerator(Path root, MinecraftVersion maximum, Equipment3DOptions options, Function<String, String> overlayName) {
        this.root = root;
        this.maximum = maximum;
        this.options = options;
        this.overlayName = overlayName;
    }

    public void generate(Collection<ModelBasedEquipment> equipments, Consumer<Overlay> callback) {
        if (equipments.isEmpty() || this.maximum.isBelow(MinecraftVersion.V1_21_6)) {
            return;
        }
        if (this.options.generateCoreShaders()) {
            this.features.includeExisting(this.root);
        }
        // EMF 按生成顺序为同一槽位的装备分配变体编号，先排序以保证每次生成的编号一致
        List<ModelBasedEquipment> orderedEquipment = new ArrayList<>(equipments);
        orderedEquipment.sort(Comparator.comparing(equipment -> equipment.assetId().asString()));
        boolean hasLayers = false;
        Equipment3DCemWriter.Variants variants = new Equipment3DCemWriter.Variants(this.root);
        try (Equipment3DLayerWriter writer = new Equipment3DLayerWriter()) {
            for (ModelBasedEquipment equipment : orderedEquipment) {
                try {
                    if (this.generateSet(equipment, variants, writer)) {
                        hasLayers = true;
                    }
                } catch (IOException | RuntimeException e) {
                    TranslationManager.warn("resource_pack.equipment3d.failed", equipment.assetId().asString(), equipment.blueprint().toString(), failureReason(e));
                }
            }
        }
        if (hasLayers) {
            this.prepareShaderOverlays();
        }
        this.overlays.values().forEach(callback);
    }

    private void prepareShaderOverlays() {
        if (this.options.generateCoreShaders()) {
            try {
                Equipment3DShaders.write(this::overlay, this.features);
            } catch (IOException | IllegalStateException | JsonParseException e) {
                CraftEngine.instance().logger().warn("Failed to write 3D equipment shaders", e);
            }
            return;
        }

        // 作者可能只复制了着色器目录，仍需在 pack.mcmeta 中注册对应的覆盖层
        for (MinecraftVersion version : Equipment3DShaders.VERSIONS) {
            if (version.isAbove(this.maximum)) {
                continue;
            }
            Path overlayRoot = this.root.resolve(this.overlayName.apply(version.packFormat().asString()));
            if (Files.isDirectory(overlayRoot.resolve(Equipment3DShaders.SHADERS))) {
                this.overlay(version);
            }
        }
    }

    private static String failureReason(Exception exception) {
        String reason = exception.getLocalizedMessage();
        if (reason == null || reason.isBlank()) {
            reason = exception.getClass().getSimpleName();
        }
        if (exception instanceof JsonSyntaxException) {
            return TranslationManager.message("resource_pack.equipment3d.invalid_project") + " (" + reason + ")";
        }
        if (exception instanceof FileSystemException || exception instanceof JsonIOException) {
            return "Could not access resource file (" + reason + ")";
        }
        return reason;
    }

    @Nullable
    private Path overlay(MinecraftVersion version) {
        if (version.isAbove(this.maximum)) {
            return null;
        }
        Overlay overlay = this.overlays.computeIfAbsent(version, key -> {
            Revision revision = Revision.since(key);
            return new Overlay(revision.minPackVersion(), revision.maxPackVersion(), this.overlayName.apply(revision.versionString()));
        });
        return this.root.resolve(overlay.directory());
    }

    private static List<Equipment3DModel> readModels(Path blueprint) throws IOException {
        JsonObject source = GsonHelper.readJsonObjectFromFile(blueprint);
        if (source == null) {
            throw new IllegalArgumentException(TranslationManager.message("resource_pack.equipment3d.invalid_project"));
        }
        return Equipment3DModel.parse(source);
    }

    private static boolean helmetAsArmor(List<Equipment3DModel> models, boolean exportHelmetAsArmor) {
        return exportHelmetAsArmor || models.stream().anyMatch(model -> model.type().equals("humanoid_baby"));
    }

    public static Set<EquipmentSlot> fallbackSlots(Path blueprint, MinecraftVersion maximum, boolean exportHelmetAsArmor) {
        if (maximum.isBelow(MinecraftVersion.V1_21_6)) {
            return Set.of();
        }
        try {
            // 服务器可能使用外部生成的资源包，加载装备时直接检查蓝图，无需解码 PNG
            List<Equipment3DModel> models = readModels(blueprint);
            boolean helmetAsArmor = helmetAsArmor(models, exportHelmetAsArmor);
            Map<String, Integer> textureIndices = Equipment3DTextures.indexTextures(models.getFirst().textures());
            Set<EquipmentSlot> slots = EnumSet.noneOf(EquipmentSlot.class);
            for (Equipment3DModel model : models) {
                for (Equipment3DProfile.Piece piece : model.profile().pieces(helmetAsArmor)) {
                    EquipmentSlot slot = slot(piece.pieceKey());
                    if (slots.contains(slot) || minimumVersion(piece.layer()).isAbove(maximum)) {
                        continue;
                    }
                    // 同一张回退贴图可能供多个部位共用，只为确实有可渲染面的部位启用 LOD
                    if (Equipment3DTextures.fallbackIndex(textureIndices, piece.layer()) >= 0 && model.hasFallbackFace(piece)) {
                        slots.add(slot);
                    }
                }
            }
            return slots;
        } catch (IOException | RuntimeException e) {
            // 蓝图解析失败时保留原装备，具体错误由资源包生成流程报告
            return Set.of();
        }
    }

    private boolean generateSet(ModelBasedEquipment equipment, Equipment3DCemWriter.Variants variants, Equipment3DLayerWriter writer) throws IOException {
        List<Equipment3DModel> models = readModels(equipment.blueprint());
        boolean helmetAsArmor = helmetAsArmor(models, equipment.exportHelmetAsArmor());
        Key id = equipment.assetId();
        // 一个蓝图可包含多套骨骼，先按槽位对应的资源 ID 汇总各模型的装备层
        Map<Key, List<LayerVariants>> layersByAsset = new LinkedHashMap<>();
        Equipment3DTextures textures = new Equipment3DTextures(id, models.getFirst().textures());
        for (Equipment3DModel model : models) {
            MinecraftVersion since = minimumVersion(model.profile().pieces().getFirst().layer());
            if (since.isAbove(this.maximum)) {
                continue;
            }
            if (model.skippedNonCube() != 0) {
                textures.warn("resource_pack.equipment3d.skipped_elements", Integer.toString(model.skippedNonCube()));
            }
            Equipment3DModel.Baked baked = model.bake(helmetAsArmor);
            boolean wroteHeadItem = !baked.headCubes().isEmpty()
                    && Equipment3DHeadWriter.write(this.overlay(MinecraftVersion.V1_21_6), model, baked, equipment.assetForSlot(EquipmentSlot.HEAD), textures);
            if (baked.faces().isEmpty()) {
                if (!wroteHeadItem) {
                    textures.warn("resource_pack.equipment3d.no_faces");
                }
                continue;
            }
            Equipment3DAtlas atlas = new Equipment3DAtlas(textures, baked.faces());
            Map<String, Key> pieceIds = new LinkedHashMap<>();
            Map<String, Integer> layerCounts = new LinkedHashMap<>();
            for (Equipment3DProfile.Piece piece : model.profile().pieces(helmetAsArmor)) {
                Key asset = equipment.assetForSlot(slot(piece.pieceKey()));
                Equipment3DLayer encoder = new Equipment3DLayer(piece, atlas, this.options.reducedDrawCalls());
                LayerVariants output = this.writeLayers(
                        asset,
                        piece.layer(),
                        encoder,
                        atlas,
                        textures,
                        writer
                );
                if (output != null) {
                    layersByAsset.computeIfAbsent(asset, key -> new ArrayList<>()).add(output);
                    pieceIds.put(piece.pieceKey(), asset);
                    layerCounts.put(piece.pieceKey(), output.packed.size());
                }
            }
            if (layerCounts.isEmpty() && !wroteHeadItem) {
                textures.warn("resource_pack.equipment3d.no_bones");
            }
            if (this.options.emfEtf() && !layerCounts.isEmpty()) {
                Key modelId = model.grouped() ? id.withSameNamespace(id.value() + "_" + model.type()) : id;
                Equipment3DCemWriter.write(
                        variants,
                        this.overlay(since),
                        model,
                        modelId,
                        textures,
                        pieceIds,
                        layerCounts
                );
            }
        }
        for (Map.Entry<Key, List<LayerVariants>> entry : layersByAsset.entrySet()) {
            this.writeEquipment(entry.getKey(), entry.getValue());
        }
        return !layersByAsset.isEmpty();
    }

    static EquipmentSlot slot(String piece) {
        return switch (piece) {
            case "helmet" -> EquipmentSlot.HEAD;
            case "chestplate", "wings" -> EquipmentSlot.CHEST;
            case "leggings" -> EquipmentSlot.LEGS;
            case "boots" -> EquipmentSlot.FEET;
            default -> piece.endsWith("_saddle") ? EquipmentSlot.SADDLE : EquipmentSlot.BODY;
        };
    }

    private static MinecraftVersion minimumVersion(String layer) {
        return switch (layer) {
            case "nautilus_body", "nautilus_saddle", "camel_husk_saddle" -> MinecraftVersion.V1_21_11;
            case "humanoid_baby" -> MinecraftVersion.V26_1;
            default -> MinecraftVersion.V1_21_6;
        };
    }

    @Nullable
    private LayerVariants writeLayers(
            Key asset,
            String layer,
            Equipment3DLayer encoder,
            Equipment3DAtlas atlas,
            Equipment3DTextures textures,
            Equipment3DLayerWriter writer
    ) throws IOException {
        Equipment3DImage image = encoder.next(atlas);
        if (image == null) {
            return null;
        }
        Path folder = this.overlay(minimumVersion(layer)).resolve("assets/" + asset.namespace() + "/textures/entity/equipment/" + layer);
        List<Layer> packed = new ArrayList<>();
        try {
            do {
                this.features.accept(layer, image);
                String name = asset.value() + "_" + packed.size();
                Path file = folder.resolve(name + ".png");
                if (packed.isEmpty()) {
                    Files.createDirectories(file.getParent());
                }
                writer.write(file, image);
                packed.add(new Layer(asset.withSameNamespace(name), DYEABLE, false));
                image = encoder.next(atlas);
            } while (image != null);
        } finally {
            writer.flush();
        }

        Key fallback = textures.writeFallback(folder, layer);
        Layer flat = null;
        if (fallback != null) {
            packed.add(new Layer(fallback, DYEABLE, false));
            flat = new Layer(fallback.withSameNamespace(fallback.value() + "_2d"), DYEABLE, false);
        }
        return new LayerVariants(EquipmentLayerType.byId(layer), packed, flat);
    }

    private void writeEquipment(Key asset, List<LayerVariants> layers) throws IOException {
        ComponentBasedEquipment packed = new ComponentBasedEquipment(asset);
        ComponentBasedEquipment flat = new ComponentBasedEquipment(ModelBasedEquipment.flatAsset(asset));
        boolean hasFallback = layers.stream().anyMatch(layer -> layer.flat != null);
        // 旧客户端遇到未知层名会拒绝整个装备文件，按版本逐步加入新层并保留已有层
        for (MinecraftVersion version : LAYER_VERSIONS) {
            boolean changed = false;
            for (LayerVariants layer : layers) {
                if (minimumVersion(layer.type.id()).equals(version)) {
                    packed.addLayer(layer.type, layer.packed);
                    // 同一槽位的部分层可能缺少 2D 贴图，这些层在远处仍使用原模型
                    flat.addLayer(layer.type, layer.flat == null ? layer.packed : List.of(layer.flat));
                    changed = true;
                }
            }
            if (changed) {
                Path folder = this.overlay(version).resolve("assets/" + asset.namespace() + "/equipment");
                ResourcePackUtils.writeJson(packed.get(), folder.resolve(asset.value() + ".json"));
                if (hasFallback) {
                    ResourcePackUtils.writeJson(flat.get(), folder.resolve(flat.assetId().value() + ".json"));
                }
            }
        }
    }

    private record LayerVariants(EquipmentLayerType type, List<Layer> packed, @Nullable Layer flat) {
    }
}
