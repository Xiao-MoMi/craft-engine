package net.momirealms.craftengine.core.pack.bedrock.item.render;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.momirealms.craftengine.core.entity.EquipmentSlot;
import net.momirealms.craftengine.core.item.component.DataComponentKeys;
import net.momirealms.craftengine.core.item.equipment.ModelBasedEquipment;
import net.momirealms.craftengine.core.pack.bedrock.BedrockInputException;
import net.momirealms.craftengine.core.pack.bedrock.BedrockResourceException;
import net.momirealms.craftengine.core.pack.bedrock.item.plan.ResolvedItemBinding;
import net.momirealms.craftengine.core.pack.bedrock.model.JavaModelResources;
import net.momirealms.craftengine.core.pack.bedrock.texture.TextureData;
import net.momirealms.craftengine.core.pack.equipment3d.BedrockArmor;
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

final class BedrockEquipmentResources {
    private static final Slot[] SLOTS = Slot.values();
    private static final List<String> ELYTRA_STATES = List.of(
            "default",
            "gliding",
            "sneaking",
            "sleeping",
            "swimming"
    );
    private static final List<String> TRIM_PATTERNS = List.of(
            "bolt",
            "coast",
            "dune",
            "eye",
            "flow",
            "host",
            "raiser",
            "rib",
            "sentry",
            "shaper",
            "silence",
            "snout",
            "spire",
            "tide",
            "vex",
            "ward",
            "wayfinder",
            "wild"
    );
    private final JavaModelResources resources;
    private final Map<Key, JsonObject> definitions = new HashMap<>();
    private final Map<TextureKey, String> textures = new HashMap<>();
    private final Map<ModelBasedEquipment, BedrockArmor> armor = new HashMap<>();

    BedrockEquipmentResources(JavaModelResources resources) {
        this.resources = resources;
    }

    Appearance resolve(ResolvedItemBinding entry, @Nullable String equipmentSlot, @Nullable Key asset, Path root) throws IOException {
        if (asset == null || equipmentSlot == null) {
            return Appearance.EMPTY;
        }
        EquipmentSlot slot = EquipmentSlot.byId(equipmentSlot);
        ModelBasedEquipment model = this.resources.armor(asset, slot);
        BedrockArmor set = null;
        Layer piece = null;
        if (model != null) {
            set = this.armor.computeIfAbsent(model, source -> BedrockArmor.write(source, root, this.resources.textures().rescale()));
            JsonObject geometry = set.piece(slot);
            if (geometry != null) {
                piece = new Layer(Slot.valueOfPiece(slot), set.texture(), geometry);
                if (slot != EquipmentSlot.CHEST || !set.hasWings()) {
                    return new Appearance(List.of(piece));
                }
            }
            BedrockArmor.Wings wings = slot == EquipmentSlot.CHEST ? set.wings() : null;
            if (wings != null) {
                Layer wingLayer = new Layer(Slot.WINGS, wings.texture(), wings.geometry());
                if (piece != null) {
                    return new Appearance(List.of(piece, wingLayer));
                }
                if (!set.failed()) {
                    return new Appearance(List.of(wingLayer));
                }
                piece = wingLayer;
            } else if (piece == null && !set.failed()) {
                TranslationManager.warn("resource_pack.equipment3d.failed", asset.asString(), model.blueprint().toString(), TranslationManager.message("resource_pack.equipment3d.no_bones"));
            }
            asset = ModelBasedEquipment.flatAsset(asset);
        }

        List<Layer> appearances = new ArrayList<>();
        if (piece != null) {
            appearances.add(piece);
        }
        JsonObject layers;
        try {
            layers = this.layers(asset, set != null);
        } catch (BedrockInputException exception) {
            if (set == null) {
                throw exception;
            }
            warn(entry, exception);
            layers = null;
        }
        if (layers == null && set == null) {
            return Appearance.EMPTY;
        }
        Integer dye = dye(entry.clientProperties().components().get(DataComponentKeys.DYED_COLOR));
        for (Slot target : SLOTS) {
            if (!target.equipmentSlot.equals(equipmentSlot) || (piece != null && target == piece.slot)) {
                continue;
            }
            // Chest armor and elytra can share an asset. A broken optional layer must not discard the other.
            try {
                TextureKey key = new TextureKey(asset, target.layer, dye);
                Layer layer = this.flatLayer(key, target, layers, set, root, entry);
                if (layer != null) {
                    appearances.add(layer);
                }
            } catch (IOException | RuntimeException exception) {
                if (set == null && !(exception instanceof BedrockResourceException)) {
                    throw exception;
                }
                warn(entry, exception);
                if (set == null) {
                    return Appearance.EMPTY;
                }
            }
        }
        return appearances.isEmpty() ? Appearance.EMPTY : new Appearance(List.copyOf(appearances));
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
    private Layer flatLayer(
            TextureKey key,
            Slot slot,
            @Nullable JsonObject layers,
            @Nullable BedrockArmor set,
            Path root,
            ResolvedItemBinding entry
    ) throws IOException {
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
            ImageUtils.writePng(image, root.resolve(texture + ".png"));
            this.textures.put(key, texture);
        }
        return new Layer(slot, texture, null);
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
            boolean rectangular = !layerType.equals("horse_body");
            // Mixed _2d assets can still reference the Java shader payload for layers without a fallback.
            if (fallback && (data.isMissing() || BedrockArmor.isPacked(image))) {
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
        BufferedImage composite = images.isEmpty() ? new BufferedImage(64, layerType.equals("horse_body") ? 64 : 32, BufferedImage.TYPE_INT_ARGB) : ImageUtils.composite(images);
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

    enum Slot {
        HELMET("head", "humanoid", "geometry.humanoid.armor.helmet", "helmet"),
        CHESTPLATE("chest", "humanoid", "geometry.humanoid.armor.chestplate", "chest"),
        LEGGINGS("legs", "humanoid_leggings", "geometry.humanoid.armor.leggings", "leg"),
        BOOTS("feet", "humanoid", "geometry.humanoid.armor.boots", "boot"),
        WINGS("chest", "wings", "geometry.elytra", "chest"),
        WOLF("body", "wolf_body", "geometry.ce.wolf.armor", null),
        HORSE("body", "horse_body", null, null);

        private final String equipmentSlot;
        private final String layer;
        private final String geometry;
        private final String visibility;

        Slot(String equipmentSlot, String layer, @Nullable String geometry, @Nullable String visibility) {
            this.equipmentSlot = equipmentSlot;
            this.layer = layer;
            this.geometry = geometry;
            this.visibility = visibility;
        }

        static Slot valueOfPiece(EquipmentSlot slot) {
            return switch (slot) {
                case HEAD -> HELMET;
                case CHEST -> CHESTPLATE;
                case LEGS -> LEGGINGS;
                case FEET -> BOOTS;
                default -> throw new IllegalArgumentException("Unsupported armor slot " + slot);
            };
        }
    }

    record Layer(Slot slot, String texture, @Nullable JsonObject model) {

        boolean supportsTrim() {
            return this.model == null && (this.slot == Slot.HELMET || this.slot == Slot.CHESTPLATE || this.slot == Slot.LEGGINGS || this.slot == Slot.BOOTS);
        }

        String alias() {
            return "ce_equipment_" + this.slot.layer;
        }

        String condition() {
            String condition = "!(context.item_slot == 'main_hand' || context.item_slot == 'off_hand') && !query.is_owner_identifier_any('geyser:item_display', 'geyser:block_display')";
            if (this.model != null) {
                return condition + " && !query.is_baby";
            }
            return this.slot == Slot.WOLF ? condition + " && query.is_owner_identifier_any('minecraft:wolf') && !query.is_baby" : condition;
        }
    }

    record Appearance(List<Layer> layers) {
        static final Appearance EMPTY = new Appearance(List.of());

        void registerVariant(Key id, boolean generated, BedrockAnimalEquipment animals, BedrockElytraEquipment elytra) {
            for (Layer layer : this.layers) {
                switch (layer.slot) {
                    case HORSE -> animals.registerHorse(id, layer.texture);
                    case WOLF -> animals.enableWolf();
                    case WINGS -> {
                        if (generated) {
                            elytra.register(id, layer);
                        }
                    }
                    default -> {
                    }
                }
            }
        }

        void addResources(
                String prefix,
                JsonObject textures,
                JsonObject geometries,
                JsonArray models,
                JsonObject controllers,
                JsonArray active
        ) {
            for (Layer layer : this.layers) {
                if (layer.slot.geometry == null) {
                    continue;
                }
                String alias = layer.alias();
                textures.addProperty(alias, layer.texture);
                textures.addProperty("ce_equipment_glint", "textures/misc/enchanted_actor_glint");
                if (layer.model != null) {
                    models.add(layer.model);
                    geometries.addProperty(alias, layer.model.getAsJsonObject("description").get("identifier").getAsString());
                } else {
                    geometries.addProperty(alias, layer.slot.geometry);
                }
                if (layer.supportsTrim()) {
                    // 客户端以 default 贴图合成 trim_path；护腿必须使用内层纹饰 UV，不能从自定义物品 ID 推断。
                    textures.addProperty("default", layer.texture);
                    geometries.addProperty("default", layer.slot.geometry);
                    for (String pattern : TRIM_PATTERNS) {
                        textures.addProperty(pattern + "_trim", "textures/trims/" + pattern + (layer.slot == Slot.LEGGINGS ? "_leggings" : ""));
                    }
                }
                JsonObject controller = new JsonObject();
                controller.addProperty("geometry", "Geometry." + alias);
                JsonArray materials = new JsonArray();
                JsonObject material = new JsonObject();
                material.addProperty("*", "variable.is_enchanted ? Material." + alias + "_enchanted : Material." + alias);
                materials.add(material);
                controller.add("materials", materials);
                JsonArray textureList = new JsonArray();
                textureList.add(layer.supportsTrim() ? "variable.has_trim ? variable.trim_path : Texture." + alias : "Texture." + alias);
                textureList.add("Texture.ce_equipment_glint");
                controller.add("textures", textureList);
                String name = "controller.render." + prefix + '.' + alias;
                controllers.add(name, controller);
                JsonObject selected = new JsonObject();
                selected.addProperty(name, layer.condition());
                active.add(selected);
            }
        }

        void addMaterialsAndScripts(JsonObject materials, JsonObject scripts, JsonObject animations) {
            if (this.layers.isEmpty()) {
                return;
            }
            StringBuilder parentSetup = new StringBuilder();
            for (Layer layer : this.layers) {
                if (layer.slot.geometry == null) {
                    continue;
                }
                String alias = layer.alias();
                boolean wings = layer.slot == Slot.WINGS;
                materials.addProperty(alias, wings ? "elytra" : "armor");
                materials.addProperty(alias + "_enchanted", wings ? "elytra_glint" : "armor_enchanted");
                if (layer.slot.visibility != null) {
                    String visible = "variable." + layer.slot.visibility + "_layer_visible";
                    parentSetup.append(visible).append(" = (").append(layer.condition()).append(") ? 0.0 : ").append(visible).append(';');
                }
                if (wings) {
                    animations.addProperty("ce_elytra_controller", "controller.animation.elytra.default");
                    for (String state : ELYTRA_STATES) {
                        animations.addProperty(state, "animation.elytra." + state);
                    }
                    JsonObject selected = new JsonObject();
                    selected.addProperty("ce_elytra_controller", layer.condition());
                    scripts.getAsJsonArray("animate").add(selected);
                    if (layer.model != null) {
                        BedrockElytraEquipment.addScaleAnimation(animations, scripts, layer.condition());
                    }
                }
            }
            if (!parentSetup.isEmpty()) {
                scripts.addProperty("parent_setup", parentSetup.toString());
            }
        }
    }
}
