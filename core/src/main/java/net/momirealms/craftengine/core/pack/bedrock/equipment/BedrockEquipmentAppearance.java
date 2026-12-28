package net.momirealms.craftengine.core.pack.bedrock.equipment;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.momirealms.craftengine.core.entity.EquipmentSlot;
import net.momirealms.craftengine.core.pack.bedrock.equipment.BedrockArmor.Layer;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public final class BedrockEquipmentAppearance {
    public static final BedrockEquipmentAppearance EMPTY = new BedrockEquipmentAppearance(List.of());
    private static final String WORN = "!(context.item_slot == 'main_hand' || context.item_slot == 'off_hand') && !query.is_owner_identifier_any('geyser:item_display', 'geyser:block_display')";
    private static final String BABY = "(query.is_baby && c.owning_entity->v.use_dedicated_baby_armor)";
    private static final List<String> ELYTRA_STATES = List.of("default", "gliding", "sneaking", "sleeping", "swimming");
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

    private final List<Piece> pieces;

    BedrockEquipmentAppearance(List<Piece> pieces) {
        this.pieces = pieces;
    }

    void registerVariant(Key id, boolean generated, BedrockAnimalEquipment animals, BedrockElytraEquipment elytra) {
        for (Piece piece : this.pieces) {
            switch (piece.slot) {
                case HORSE -> animals.registerHorse(id, piece.layers.getFirst().texture().path());
                case WOLF -> animals.enableWolf();
                case WINGS -> {
                    if (generated) {
                        elytra.register(id, piece.layers);
                    }
                }
                default -> {
                }
            }
        }
    }

    public void addResources(
            String prefix,
            JsonObject textures,
            JsonObject geometries,
            JsonArray models,
            JsonObject controllers,
            JsonArray active
    ) {
        for (Piece piece : this.pieces) {
            Slot slot = piece.slot;
            if (slot.geometry == null) {
                continue;
            }
            textures.addProperty("ce_equipment_glint", "textures/misc/enchanted_actor_glint");
            String material = slot.alias;
            String condition = piece.condition();
            boolean trim = !piece.modeled() && slot.humanoid();
            if (trim) {
                textures.addProperty("default", piece.layers.getFirst().texture().path());
                geometries.addProperty("default", slot.geometry);
                for (String pattern : TRIM_PATTERNS) {
                    textures.addProperty(pattern + "_trim", "textures/trims/" + pattern + (slot == Slot.LEGGINGS ? "_leggings" : ""));
                }
            }
            for (int i = 0; i < piece.layers.size(); i++) {
                Layer layer = piece.layers.get(i);
                String alias = i == 0 ? material : material + "_" + i;
                JsonObject geometry = layer.geometry();
                if (geometry == null) {
                    geometries.addProperty(alias, slot.geometry);
                } else {
                    models.add(geometry);
                    geometries.addProperty(alias, geometry.getAsJsonObject("description").get("identifier").getAsString());
                }
                JsonObject controller = new JsonObject();
                String texture = layer.texture().bind(alias, textures, controller);
                controller.addProperty("geometry", "Geometry." + alias);
                JsonArray materials = new JsonArray(1);
                materials.add(GsonHelper.createObject("*", new JsonPrimitive("variable.is_enchanted ? Material." + material + "_enchanted : Material." + material)));
                controller.add("materials", materials);
                JsonArray rendered = new JsonArray(2);
                rendered.add(trim ? "variable.has_trim ? variable.trim_path : " + texture : texture);
                rendered.add("Texture.ce_equipment_glint");
                controller.add("textures", rendered);
                String name = "controller.render." + prefix + '.' + alias;
                controllers.add(name, controller);
                active.add(GsonHelper.createObject(name, new JsonPrimitive(condition)));
            }
        }
    }

    public void addMaterialsAndScripts(JsonObject materials, JsonObject scripts, JsonObject animations) {
        if (this.pieces.isEmpty()) {
            return;
        }
        StringBuilder parentSetup = new StringBuilder();
        for (Piece piece : this.pieces) {
            Slot slot = piece.slot;
            if (slot.geometry == null) {
                continue;
            }
            boolean wings = slot == Slot.WINGS;
            materials.addProperty(slot.alias, wings ? "elytra" : "armor");
            materials.addProperty(slot.alias + "_enchanted", wings ? "elytra_glint" : "armor_enchanted");
            if (slot.visibility != null) {
                parentSetup.append('(').append(piece.condition()).append(") ? { variable.").append(slot.visibility).append("_layer_visible = 0.0; };");
            }
            if (wings) {
                animations.addProperty("ce_elytra_controller", "controller.animation.elytra.default");
                for (String state : ELYTRA_STATES) {
                    animations.addProperty(state, "animation.elytra." + state);
                }
                scripts.getAsJsonArray("animate").add(GsonHelper.createObject("ce_elytra_controller", new JsonPrimitive(piece.condition())));
                if (piece.modeled()) {
                    BedrockElytraEquipment.addScaleAnimation(animations, scripts, piece.condition());
                }
            }
        }
        if (!parentSetup.isEmpty()) {
            scripts.addProperty("parent_setup", parentSetup.toString());
        }
    }

    record Piece(Slot slot, List<Layer> layers) {

        boolean modeled() {
            return this.layers.getFirst().geometry() != null;
        }

        String condition() {
            if (this.slot == Slot.WOLF) {
                return WORN + " && query.is_owner_identifier_any('minecraft:wolf') && !query.is_baby";
            }
            if (this.slot == Slot.WINGS) {
                return this.modeled() ? WORN + " && !query.is_baby" : WORN;
            }
            if (this.slot.baby()) {
                return WORN + " && " + BABY;
            }
            return this.modeled() ? WORN + " && !" + BABY : WORN;
        }
    }

    enum Slot {
        HELMET(EquipmentSlot.HEAD, "humanoid", "geometry.humanoid.armor.helmet", "helmet"),
        CHESTPLATE(EquipmentSlot.CHEST, "humanoid", "geometry.humanoid.armor.chestplate", "chest"),
        LEGGINGS(EquipmentSlot.LEGS, "humanoid_leggings", "geometry.humanoid.armor.leggings", "leg"),
        BOOTS(EquipmentSlot.FEET, "humanoid", "geometry.humanoid.armor.boots", "boot"),
        BABY_HELMET(EquipmentSlot.HEAD, "humanoid_baby", "geometry.humanoid.baby.armor.helmet", "helmet"),
        BABY_CHESTPLATE(EquipmentSlot.CHEST, "humanoid_baby", "geometry.humanoid.baby.armor.chestplate", "chest"),
        BABY_LEGGINGS(EquipmentSlot.LEGS, "humanoid_baby", "geometry.humanoid.baby.armor.leggings", "leg"),
        BABY_BOOTS(EquipmentSlot.FEET, "humanoid_baby", "geometry.humanoid.baby.armor.boots", "boot"),
        WINGS(EquipmentSlot.CHEST, "wings", "geometry.elytra", "chest"),
        WOLF(EquipmentSlot.BODY, "wolf_body", "geometry.ce.wolf.armor", null),
        HORSE(EquipmentSlot.BODY, "horse_body", null, null);

        final EquipmentSlot slot;
        final String layer;
        private final String geometry;
        private final String visibility;
        private final String alias;

        Slot(EquipmentSlot slot, String layer, @Nullable String geometry, @Nullable String visibility) {
            this.slot = slot;
            this.layer = layer;
            this.geometry = geometry;
            this.visibility = visibility;
            this.alias = "ce_equipment_" + layer;
        }

        boolean baby() {
            return this.layer.equals("humanoid_baby");
        }

        boolean humanoid() {
            return this.layer.equals("humanoid") || this == LEGGINGS;
        }

        String profile() {
            return this == LEGGINGS ? "humanoid" : this.layer;
        }

        boolean applies(@Nullable BedrockArmor armor) {
            if (armor == null) {
                return !this.baby();
            }
            return armor.needsProfile(this.profile());
        }
    }
}
