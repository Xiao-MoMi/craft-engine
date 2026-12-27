package net.momirealms.craftengine.core.pack.equipment3d;

import com.google.common.hash.HashCode;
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
        this.generate(equipments, callback, new Equipment3DImageCache(), null);
    }

    public void generate(Collection<ModelBasedEquipment> equipments, Consumer<Overlay> callback, Equipment3DImageCache cache, @Nullable Map<Path, HashCode> generated) {
        if (equipments.isEmpty() || this.maximum.isBelow(MinecraftVersion.V1_21_6)) {
            return;
        }
        if (this.options.generateCoreShaders()) {
            this.features.includeExisting(this.root);
        }
        // EMF assigns variant numbers in order across sets sharing the same slot.
        List<ModelBasedEquipment> ordered = new ArrayList<>(equipments);
        ordered.sort(Comparator.comparing(equipment -> equipment.assetId().asString()));
        boolean hasLayers = false;
        Equipment3DCemWriter.Variants variants = new Equipment3DCemWriter.Variants(this.root);
        try (Equipment3DLayerWriter writer = new Equipment3DLayerWriter(cache, generated)) {
            for (ModelBasedEquipment equipment : ordered) {
                try {
                    hasLayers |= this.generateSet(equipment, variants, writer);
                } catch (IOException | RuntimeException e) {
                    TranslationManager.warn("resource_pack.equipment3d.failed", equipment.assetId().asString(), equipment.blueprint().toString(), failureReason(e));
                }
            }
        }
        if (hasLayers && this.options.generateCoreShaders()) {
            try {
                Equipment3DShaders.write(this::overlay, this.features);
            } catch (IOException | IllegalStateException | JsonParseException e) {
                CraftEngine.instance().logger().warn("Failed to write 3D equipment shaders", e);
            }
        } else if (hasLayers) {
            // A pack author may copy the generated shader folders back without copying pack.mcmeta.
            for (MinecraftVersion version : Equipment3DShaders.VERSIONS) {
                if (version.isAtOrBelow(this.maximum) && Files.isDirectory(this.root.resolve(this.overlayName.apply(version.packFormat().asString())).resolve(Equipment3DShaders.SHADERS))) {
                    this.overlay(version);
                }
            }
        }
        this.overlays.values().forEach(callback);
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
            // Servers may use an externally generated pack. Inspect the blueprint once without decoding any PNGs.
            List<Equipment3DModel> models = readModels(blueprint);
            boolean helmetAsArmor = helmetAsArmor(models, exportHelmetAsArmor);
            Map<String, Integer> indices = Equipment3DTextures.indexTextures(models.getFirst().textures());
            Set<EquipmentSlot> slots = EnumSet.noneOf(EquipmentSlot.class);
            for (Equipment3DModel model : models) {
                for (Equipment3DProfile.Piece piece : model.profile().pieces(helmetAsArmor)) {
                    EquipmentSlot slot = slot(piece.pieceKey());
                    if (slots.contains(slot) || minimum(piece.layer()).isAbove(maximum) || Equipment3DTextures.fallbackIndex(indices, piece.layer()) < 0) {
                        continue;
                    }
                    if (model.hasFallbackFace(piece)) {
                        slots.add(slot);
                    }
                }
            }
            return slots;
        } catch (IOException | RuntimeException e) {
            // Pack generation reports invalid projects. A failed preview must not replace the original equipment.
            return Set.of();
        }
    }

    private boolean generateSet(ModelBasedEquipment equipment, Equipment3DCemWriter.Variants variants, Equipment3DLayerWriter writer) throws IOException {
        List<Equipment3DModel> models = readModels(equipment.blueprint());
        boolean helmetAsArmor = helmetAsArmor(models, equipment.exportHelmetAsArmor());
        Key id = equipment.assetId();
        Map<Key, List<Layers>> assets = new LinkedHashMap<>();
        Equipment3DTextures textures = new Equipment3DTextures(id, models.getFirst().textures());
        for (Equipment3DModel model : models) {
            MinecraftVersion since = minimum(model.profile().pieces().getFirst().layer());
            if (since.isAbove(this.maximum)) {
                continue;
            }
            if (model.skippedNonCube() != 0) {
                textures.warn("resource_pack.equipment3d.skipped_elements", Integer.toString(model.skippedNonCube()));
            }
            Equipment3DModel.Baked baked = model.bake(helmetAsArmor);
            boolean hasHead = !baked.headCubes().isEmpty() && Equipment3DHeadWriter.write(this.overlay(MinecraftVersion.V1_21_6), model, baked, equipment.assetForSlot(EquipmentSlot.HEAD), textures);
            if (baked.faces().isEmpty()) {
                if (!hasHead) {
                    textures.warn("resource_pack.equipment3d.no_faces");
                }
                continue;
            }
            Equipment3DAtlas atlas = new Equipment3DAtlas(textures, baked.faces());
            Map<String, Key> pieceIds = new LinkedHashMap<>();
            Map<String, Integer> counts = new LinkedHashMap<>();
            for (Equipment3DProfile.Piece piece : model.profile().pieces(helmetAsArmor)) {
                Key asset = equipment.assetForSlot(slot(piece.pieceKey()));
                Equipment3DLayer layer = new Equipment3DLayer(piece, atlas, this.options.reducedDrawCalls());
                Layers output = this.writeLayers(
                        asset,
                        piece.layer(),
                        layer,
                        atlas,
                        textures,
                        writer
                );
                if (output != null) {
                    assets.computeIfAbsent(asset, key -> new ArrayList<>()).add(output);
                    pieceIds.put(piece.pieceKey(), asset);
                    counts.put(piece.pieceKey(), output.packed.size());
                }
            }
            if (counts.isEmpty() && !hasHead) {
                textures.warn("resource_pack.equipment3d.no_bones");
            }
            if (this.options.emfEtf() && !counts.isEmpty()) {
                Key modelId = model.grouped() ? id.withSameNamespace(id.value() + "_" + model.type()) : id;
                Equipment3DCemWriter.write(
                        variants,
                        this.overlay(since),
                        model,
                        modelId,
                        textures,
                        pieceIds,
                        counts
                );
            }
        }
        for (Map.Entry<Key, List<Layers>> entry : assets.entrySet()) {
            this.writeEquipment(entry.getKey(), entry.getValue());
        }
        return !assets.isEmpty();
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

    private static MinecraftVersion minimum(String layer) {
        return switch (layer) {
            case "nautilus_body", "nautilus_saddle", "camel_husk_saddle" -> MinecraftVersion.V1_21_11;
            case "humanoid_baby" -> MinecraftVersion.V26_1;
            default -> MinecraftVersion.V1_21_6;
        };
    }

    @Nullable
    private Layers writeLayers(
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
        Path folder = this.overlay(minimum(layer)).resolve("assets/" + asset.namespace() + "/textures/entity/equipment/" + layer);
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
        return new Layers(EquipmentLayerType.byId(layer), packed, flat);
    }

    private void writeEquipment(Key asset, List<Layers> layers) throws IOException {
        ComponentBasedEquipment packed = new ComponentBasedEquipment(asset);
        ComponentBasedEquipment flat = new ComponentBasedEquipment(ModelBasedEquipment.flatAsset(asset));
        boolean fallback = layers.stream().anyMatch(layer -> layer.flat != null);
        // Unknown layer names invalidate the whole equipment asset. Each revision extends the previous JSON.
        for (MinecraftVersion version : LAYER_VERSIONS) {
            boolean changed = false;
            for (Layers layer : layers) {
                if (minimum(layer.type.id()).equals(version)) {
                    packed.addLayer(layer.type, layer.packed);
                    flat.addLayer(layer.type, layer.flat == null ? layer.packed : List.of(layer.flat));
                    changed = true;
                }
            }
            if (changed) {
                Path folder = this.overlay(version).resolve("assets/" + asset.namespace() + "/equipment");
                ResourcePackUtils.writeJson(packed.get(), folder.resolve(asset.value() + ".json"));
                if (fallback) {
                    ResourcePackUtils.writeJson(flat.get(), folder.resolve(flat.assetId().value() + ".json"));
                }
            }
        }
    }

    private record Layers(EquipmentLayerType type, List<Layer> packed, @Nullable Layer flat) {
    }
}
