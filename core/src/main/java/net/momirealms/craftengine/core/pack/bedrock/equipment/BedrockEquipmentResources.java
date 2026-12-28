package net.momirealms.craftengine.core.pack.bedrock.equipment;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.momirealms.craftengine.core.entity.EquipmentSlot;
import net.momirealms.craftengine.core.item.component.DataComponentKeys;
import net.momirealms.craftengine.core.item.equipment.ModelBasedEquipment;
import net.momirealms.craftengine.core.pack.bedrock.BedrockInputException;
import net.momirealms.craftengine.core.pack.bedrock.BedrockResourceException;
import net.momirealms.craftengine.core.pack.bedrock.equipment.BedrockEquipmentAppearance.Piece;
import net.momirealms.craftengine.core.pack.bedrock.equipment.BedrockEquipmentAppearance.Slot;
import net.momirealms.craftengine.core.pack.bedrock.item.plan.ResolvedItemBinding;
import net.momirealms.craftengine.core.pack.bedrock.model.JavaModelResources;
import net.momirealms.craftengine.core.pack.bedrock.output.BedrockItemAssets;
import net.momirealms.craftengine.core.pack.bedrock.texture.TextureData;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DImage;
import net.momirealms.craftengine.core.plugin.locale.TranslationManager;
import net.momirealms.craftengine.core.util.ImageUtils;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class BedrockEquipmentResources {
    private static final Slot[] SLOTS = Slot.values();
    private final JavaModelResources resources;
    private final BedrockItemAssets assets;
    private final BedrockAnimalEquipment animals = new BedrockAnimalEquipment();
    private final BedrockElytraEquipment elytra = new BedrockElytraEquipment();
    private final Map<Key, JsonObject> definitions = new HashMap<>();
    private final Map<TextureKey, String> textures = new HashMap<>();
    private final Map<ModelBasedEquipment, BedrockArmor> armor = new HashMap<>();

    public BedrockEquipmentResources(JavaModelResources resources, BedrockItemAssets assets) {
        this.resources = resources;
        this.assets = assets;
    }

    public void registerVariant(Key id, boolean generated, BedrockEquipmentAppearance appearance) {
        appearance.registerVariant(id, generated, this.animals, this.elytra);
    }

    public void discard(Key id) {
        this.animals.discard(id);
        this.elytra.discard(id);
    }

    public Map<Key, Integer> writeShared() throws IOException {
        this.animals.write(this.assets.root());
        return this.elytra.write(this.assets);
    }

    public BedrockEquipmentAppearance resolve(ResolvedItemBinding entry, @Nullable String equipmentSlot, @Nullable Key asset) throws IOException {
        Path root = this.assets.root();
        if (asset == null || equipmentSlot == null) {
            return BedrockEquipmentAppearance.EMPTY;
        }
        EquipmentSlot slot = EquipmentSlot.byId(equipmentSlot);
        ModelBasedEquipment model = this.resources.armor(asset, slot);
        BedrockArmor set = null;
        if (model != null) {
            set = this.armor.computeIfAbsent(model, source -> BedrockArmor.write(source, root, this.resources.textures().rescale()));
            asset = ModelBasedEquipment.flatAsset(asset);
        }

        List<Piece> pieces = new ArrayList<>(2);
        JsonObject flat = null;
        boolean loaded = false;
        for (Slot target : SLOTS) {
            if (target.slot != slot || !target.applies(set)) {
                continue;
            }
            if (set != null) {
                List<BedrockArmor.Layer> layers = set.layers(target.profile(), slot);
                if (!layers.isEmpty()) {
                    pieces.add(new Piece(target, layers));
                    continue;
                }
            }
            // 同一个胸槽可同时有胸甲和鞘翅，只有缺失的部件才读取平面回退。
            try {
                if (!loaded) {
                    loaded = true;
                    flat = this.layers(asset, set != null);
                }
                Integer dye = dye(entry.clientProperties().components().get(DataComponentKeys.DYED_COLOR));
                TextureKey key = new TextureKey(asset, target.layer, dye);
                Piece fallback = this.flatLayer(key, target, flat, set, entry);
                if (fallback != null) {
                    pieces.add(fallback);
                }
            } catch (IOException | RuntimeException exception) {
                if (set == null && !(exception instanceof BedrockResourceException)) {
                    throw exception;
                }
                warn(entry, exception);
                if (set == null) {
                    return BedrockEquipmentAppearance.EMPTY;
                }
            }
        }
        return pieces.isEmpty() ? BedrockEquipmentAppearance.EMPTY : new BedrockEquipmentAppearance(List.copyOf(pieces));
    }

    private static void warn(ResolvedItemBinding entry, Exception exception) {
        JsonElement equipment = entry.clientProperties().components().get(DataComponentKeys.EQUIPPABLE);
        TranslationManager.warn("resource_pack.bedrock.item.armor_skipped", entry.bedrockId().asString(), equipment.toString(), exception.getLocalizedMessage());
    }

    @Nullable
    private JsonObject layers(Key asset, boolean fallback) throws BedrockInputException {
        JsonObject definition = this.definitions.get(asset);
        if (definition == null) {
            try {
                definition = this.resources.pack().readJson("assets/" + asset.namespace() + "/equipment/" + asset.value() + ".json");
            } catch (IOException | RuntimeException exception) {
                throw new BedrockInputException(exception);
            }
            if (definition == null) {
                if (fallback) {
                    return null;
                }
                throw new BedrockInputException("Missing equipment definition " + asset);
            }
            this.definitions.put(asset, definition);
        }
        if (!definition.has("layers")) {
            return null;
        }
        if (!(definition.get("layers") instanceof JsonObject layers)) {
            throw new BedrockInputException("Expected an object for layers in equipment " + asset);
        }
        return layers;
    }

    @Nullable
    private Piece flatLayer(TextureKey key, Slot slot, @Nullable JsonObject layers, @Nullable BedrockArmor set, ResolvedItemBinding entry) throws IOException {
        String texture = this.textures.get(key);
        if (texture == null) {
            BufferedImage image = null;
            if (layers != null && layers.has(slot.layer)) {
                try {
                    if (!(layers.get(slot.layer) instanceof JsonArray parts)) {
                        throw new BedrockInputException("Expected an array for layers." + slot.layer + " in equipment " + key.asset);
                    }
                    image = this.compose(parts, slot.layer, key.dye, set != null);
                } catch (IOException | RuntimeException exception) {
                    if (set == null) {
                        throw exception;
                    }
                    warn(entry, exception);
                }
            }
            if (image == null && set != null) {
                BufferedImage embedded = set.fallback(slot.layer);
                if (embedded != null) {
                    image = this.resources.textures().rescale().resize(embedded);
                }
            }
            if (image == null) {
                return null;
            }
            texture = "textures/ce/equipment/" + key.asset.namespace() + '/' + key.asset.value() + '/' + slot.layer + (key.dye == null ? "_undyed" : "_" + Integer.toHexString(key.dye));
            ImageUtils.writePng(image, this.assets.root().resolve(texture + ".png"));
            this.textures.put(key, texture);
        }
        return new Piece(slot, List.of(new BedrockArmor.Layer(BedrockEquipmentTexture.single(texture), null)));
    }

    @Nullable
    private BufferedImage compose(JsonArray layers, String layerType, @Nullable Integer dye, boolean fallback) throws IOException {
        List<BufferedImage> images = new ArrayList<>(layers.size());
        boolean excluded = false;
        for (JsonElement element : layers) {
            if (!(element instanceof JsonObject layer) || !(layer.get("texture") instanceof JsonPrimitive name) || !name.isString()) {
                throw new BedrockInputException("Expected a texture name in equipment layer " + layerType);
            }
            Integer color = layerColor(layer, dye);
            if (color == null) {
                continue;
            }
            Key texture = Key.of(name.getAsString());
            Key path = Key.of(texture.namespace(), "entity/equipment/" + layerType + '/' + texture.value());
            TextureData data = this.resources.textures().readStandalone(path);
            if (data.animation() != null) {
                throw new BedrockResourceException("resource_pack.bedrock.reason.armor_animation", path.asString());
            }
            BufferedImage image = data.image();
            boolean rectangular = !layerType.equals("horse_body") && !layerType.equals("humanoid_baby");
            // Mixed _2d assets can still reference the Java shader payload for layers without a fallback.
            if (fallback && (data.isMissing() || Equipment3DImage.isPacked(image))) {
                return null;
            }
            if (data.isMissing()) {
                images.add(rectangular ? ImageUtils.resize(image, image.getWidth() * 2, image.getHeight()) : image);
                continue;
            }
            if (image.getWidth() != image.getHeight() * (rectangular ? 2 : 1)) {
                throw new BedrockResourceException("resource_pack.bedrock.reason.armor_aspect_ratio", path.asString());
            }
            excluded |= data.rescaleExcluded();
            images.add(color == 0xffffff ? image : ImageUtils.multiplyColor(image, color));
        }
        BufferedImage composite = images.isEmpty() ? new BufferedImage(64, layerType.equals("horse_body") || layerType.equals("humanoid_baby") ? 64 : 32, BufferedImage.TYPE_INT_ARGB) : ImageUtils.composite(images);
        return excluded ? composite : this.resources.textures().rescale().resize(composite);
    }

    @Nullable
    private static Integer layerColor(JsonObject layer, @Nullable Integer dye) throws BedrockInputException {
        if (!layer.has("dyeable")) {
            return 0xffffff;
        }
        if (!(layer.get("dyeable") instanceof JsonObject dyeable)) {
            throw new BedrockInputException("Expected an object for dyeable in equipment layer");
        }
        if (dye != null || !dyeable.has("color_when_undyed")) {
            return dye;
        }
        if (!(dyeable.get("color_when_undyed") instanceof JsonPrimitive color) || !color.isNumber()) {
            throw new BedrockInputException("Expected a numeric color_when_undyed in equipment layer");
        }
        return color.getAsInt() & 0xffffff;
    }

    @Nullable
    private static Integer dye(@Nullable JsonElement value) {
        if (value == null || value.isJsonNull()) {
            return null;
        }
        return (value.isJsonObject() ? value.getAsJsonObject().get("rgb").getAsInt() : value.getAsInt()) & 0xffffff;
    }

    private record TextureKey(Key asset, String layer, @Nullable Integer dye) {
    }
}
