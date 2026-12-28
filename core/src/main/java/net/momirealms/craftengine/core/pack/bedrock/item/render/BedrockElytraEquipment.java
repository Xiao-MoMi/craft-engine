package net.momirealms.craftengine.core.pack.bedrock.item.render;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.core.pack.bedrock.output.BedrockItemAssets;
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

public final class BedrockElytraEquipment {
    private static final String VARIANT = "query.has_property('" + ELYTRA_VARIANT_PROPERTY + "') ? query.property('" + ELYTRA_VARIANT_PROPERTY + "') : 0";
    private static final String SCALE_ANIMATION = "animation.ce.elytra_scale";
    private final Map<Key, BedrockEquipmentResources.Layer> layers = new LinkedHashMap<>();

    void register(Key item, BedrockEquipmentResources.Layer layer) {
        this.layers.put(item, layer);
    }

    public void discard(Key id) {
        this.layers.remove(id);
    }

    static void addScaleAnimation(JsonObject animations, JsonObject scripts, String condition) {
        animations.addProperty("ce_elytra_scale", SCALE_ANIMATION);
        JsonObject selected = new JsonObject();
        selected.addProperty("ce_elytra_scale", condition);
        scripts.getAsJsonArray("animate").add(selected);
    }

    public Map<Key, Integer> write(BedrockItemAssets assets) throws IOException {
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
        // 将原版几何排在前面，补偿动画只需比较一次款式编号。
        List<Map.Entry<Key, BedrockEquipmentResources.Layer>> ordered = new ArrayList<>(this.layers.entrySet());
        ordered.sort(Comparator.comparing(entry -> entry.getValue().model() != null));
        int flatCount = 0;
        Map<Key, Integer> variants = new HashMap<>();
        Map<Variant, Integer> indices = new HashMap<>();
        for (Map.Entry<Key, BedrockEquipmentResources.Layer> entry : ordered) {
            BedrockEquipmentResources.Layer layer = entry.getValue();
            // 物品几何提交后再取共享 ID，避免引用被去重的模型。
            String geometry = layer.model() == null ? null : assets.writeEntityGeometry(layer.model());
            Integer existing = indices.putIfAbsent(new Variant(layer.texture(), geometry), textures.size());
            if (existing != null) {
                variants.put(entry.getKey(), existing);
                continue;
            }
            variants.put(entry.getKey(), textures.size());
            String alias = "wing_" + textures.size();
            textureDefinitions.addProperty(alias, layer.texture());
            textures.add("Texture." + alias);
            if (geometry == null) {
                geometries.add("Geometry.default");
                flatCount++;
            } else {
                geometryDefinitions.addProperty(alias, geometry);
                geometries.add("Geometry." + alias);
            }
        }
        if (geometryDefinitions.size() > 1) {
            addScaleAnimation(description.getAsJsonObject("animations"), description.getAsJsonObject("scripts"), "(" + VARIANT + ") > " + flatCount);
            writeScaleAnimation(root);
        }

        JsonObject controller = new JsonObject();
        controller.addProperty("geometry", ResourcePackUtils.selectBedrockResource(controller, "geometries", "Array.ce_wing_geometry", geometries, VARIANT));
        JsonArray materials = new JsonArray();
        JsonObject material = new JsonObject();
        material.addProperty("*", "variable.is_enchanted ? Material.enchanted : Material.default");
        materials.add(material);
        controller.add("materials", materials);
        JsonArray renderedTextures = new JsonArray();
        renderedTextures.add(ResourcePackUtils.selectBedrockResource(controller, "textures", "Array.ce_wings", textures, VARIANT));
        renderedTextures.add("Texture.enchanted");
        controller.add("textures", renderedTextures);
        JsonObject controllers = new JsonObject();
        controllers.add("controller.render.ce.elytra", controller);
        ResourcePackUtils.writeJson(attachable, root.resolve("attachables/ce_elytra.json"));
        ResourcePackUtils.writeBedrockJson(RENDER_CONTROLLER, "render_controllers", controllers, root.resolve("render_controllers/ce_elytra.json"));
        return Map.copyOf(variants);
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

    private record Variant(String texture, @Nullable String geometry) {
    }
}
