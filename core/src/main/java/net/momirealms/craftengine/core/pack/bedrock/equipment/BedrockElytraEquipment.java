package net.momirealms.craftengine.core.pack.bedrock.equipment;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.momirealms.craftengine.core.pack.bedrock.output.BedrockItemAssets;
import net.momirealms.craftengine.core.pack.bedrock.equipment.BedrockArmor.Layer;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.ResourcePackUtils;
import net.momirealms.craftengine.core.util.VectorUtils;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static net.momirealms.craftengine.bedrock.BedrockPackLayout.ELYTRA_VARIANT_PROPERTY;
import static net.momirealms.craftengine.bedrock.BedrockPackLayout.FORMAT_VERSION;
import static net.momirealms.craftengine.core.pack.bedrock.BedrockFormatVersions.ANIMATION;
import static net.momirealms.craftengine.core.pack.bedrock.BedrockFormatVersions.ATTACHABLE;
import static net.momirealms.craftengine.core.pack.bedrock.BedrockFormatVersions.RENDER_CONTROLLER;

final class BedrockElytraEquipment {
    private static final String VARIANT = "variable.ce_elytra_variant";
    private static final String CONTROLLER = "controller.render.ce.elytra";
    private static final String SCALE_ANIMATION = "animation.ce.elytra_scale";
    private final Map<Key, List<Layer>> layers = new LinkedHashMap<>();

    void register(Key item, List<Layer> layers) {
        if (layers.isEmpty()) {
            this.discard(item);
        } else {
            this.layers.put(item, List.copyOf(layers));
        }
    }

    void discard(Key id) {
        this.layers.remove(id);
    }

    static void addScaleAnimation(JsonObject animations, JsonObject scripts, String condition) {
        animations.addProperty("ce_elytra_scale", SCALE_ANIMATION);
        JsonObject selected = new JsonObject();
        selected.addProperty("ce_elytra_scale", condition);
        scripts.getAsJsonArray("animate").add(selected);
    }

    Map<Key, Integer> write(BedrockItemAssets assets) throws IOException {
        if (this.layers.isEmpty()) {
            return Map.of();
        }
        Path root = assets.root();
        JsonObject attachable = GsonHelper.readJsonFromResource("/bedrock/equipment/elytra.attachable.json").getAsJsonObject();
        attachable.addProperty(FORMAT_VERSION, ATTACHABLE);
        JsonObject description = attachable.getAsJsonObject("minecraft:attachable").getAsJsonObject("description");
        JsonObject textureDefinitions = description.getAsJsonObject("textures");
        JsonObject geometryDefinitions = description.getAsJsonObject("geometry");
        JsonArray textures = new JsonArray();
        textures.add("Texture.default");
        JsonArray geometries = new JsonArray();
        geometries.add("Geometry.default");
        JsonArray active = description.getAsJsonArray("render_controllers");
        JsonObject controllers = new JsonObject();
        JsonObject base = new JsonObject();
        controllers.add(CONTROLLER, base);
        // 平面、带静态底层的 3D、纯动画 3D 依次编号，静态数组和缩放条件都只需判断一次范围。
        List<Map.Entry<Key, List<Layer>>> ordered = new ArrayList<>(this.layers.entrySet());
        ordered.sort(Comparator.comparingInt(entry -> order(entry.getValue().getFirst())));
        int flatCount = 0;
        Map<Key, Integer> variants = new HashMap<>();
        Map<List<Part>, Integer> indices = new HashMap<>();
        for (Map.Entry<Key, List<Layer>> entry : ordered) {
            List<Layer> layers = entry.getValue();
            List<Part> parts = new ArrayList<>(layers.size());
            for (Layer layer : layers) {
                String geometry = layer.geometry() == null ? null : assets.writeEntityGeometry(layer.geometry());
                parts.add(new Part(layer.texture().path(), geometry, layer.texture().animated()));
            }
            int variant = indices.size() + 1;
            Integer existing = indices.putIfAbsent(parts, variant);
            if (existing != null) {
                variants.put(entry.getKey(), existing);
                continue;
            }
            variants.put(entry.getKey(), variant);
            if (parts.getFirst().geometry == null) {
                flatCount++;
            }
            for (int i = 0; i < parts.size(); i++) {
                Part part = parts.get(i);
                String alias = "wing_" + variant + (i == 0 ? "" : "_" + i);
                String geometry = "Geometry.default";
                if (part.geometry != null) {
                    geometryDefinitions.addProperty(alias, part.geometry);
                    geometry = "Geometry." + alias;
                }
                if (!part.animated) {
                    textureDefinitions.addProperty(alias, part.path);
                    textures.add("Texture." + alias);
                    geometries.add(geometry);
                    continue;
                }
                JsonObject controller = new JsonObject();
                String texture = layers.get(i).texture().bind(alias, textureDefinitions, controller);
                bind(controller, geometry, texture);
                String name = CONTROLLER + '.' + alias;
                controllers.add(name, controller);
                active.add(GsonHelper.createObject(name, new JsonPrimitive(VARIANT + " == " + variant)));
            }
        }
        JsonObject scripts = description.getAsJsonObject("scripts");
        JsonArray prepare = new JsonArray();
        prepare.add(VARIANT + " = query.has_property('" + ELYTRA_VARIANT_PROPERTY + "') ? query.property('" + ELYTRA_VARIANT_PROPERTY + "') : 0;");
        prepare.add(VARIANT + " = " + VARIANT + " > 0 && " + VARIANT + " <= " + indices.size() + " ? " + VARIANT + " : 0;");
        scripts.add("pre_animation", prepare);
        if (indices.size() > flatCount) {
            addScaleAnimation(description.getAsJsonObject("animations"), scripts, VARIANT + " > " + flatCount);
            writeScaleAnimation(root);
        }
        if (indices.size() >= textures.size()) {
            active.set(0, GsonHelper.createObject(CONTROLLER, new JsonPrimitive(VARIANT + " < " + textures.size())));
        }
        String geometry = ResourcePackUtils.selectBedrockResource(base, "geometries", "Array.ce_wing_geometry", geometries, VARIANT);
        String texture = ResourcePackUtils.selectBedrockResource(base, "textures", "Array.ce_wings", textures, VARIANT);
        bind(base, geometry, texture);
        ResourcePackUtils.writeJson(attachable, root.resolve("attachables/ce_elytra.json"));
        ResourcePackUtils.writeBedrockJson(RENDER_CONTROLLER, "render_controllers", controllers, root.resolve("render_controllers/ce_elytra.json"));
        return Map.copyOf(variants);
    }

    private static int order(Layer first) {
        if (first.geometry() == null) {
            return 0;
        }
        return first.texture().animated() ? 2 : 1;
    }

    private static void bind(JsonObject controller, String geometry, String texture) {
        controller.addProperty("geometry", geometry);
        JsonArray materials = new JsonArray();
        JsonObject material = new JsonObject();
        material.addProperty("*", "variable.is_enchanted ? Material.enchanted : Material.default");
        materials.add(material);
        controller.add("materials", materials);
        JsonArray renderedTextures = new JsonArray();
        renderedTextures.add(texture);
        renderedTextures.add("Texture.enchanted");
        controller.add("textures", renderedTextures);
    }

    private static void writeScaleAnimation(Path root) throws IOException {
        JsonObject bones = new JsonObject();
        JsonObject scale = GsonHelper.createObject("scale", VectorUtils.toJson(1, 1, 0.5f));
        bones.add("ce_left_wing", scale);
        bones.add("ce_right_wing", scale);
        JsonObject animation = new JsonObject();
        animation.addProperty("loop", true);
        animation.add("bones", bones);
        ResourcePackUtils.writeBedrockJson(ANIMATION, "animations", GsonHelper.createObject(SCALE_ANIMATION, animation), root.resolve("animations/ce_elytra.animation.json"));
    }

    private record Part(String path, @Nullable String geometry, boolean animated) {
    }
}
