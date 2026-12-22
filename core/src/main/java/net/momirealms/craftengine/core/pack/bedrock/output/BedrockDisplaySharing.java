package net.momirealms.craftengine.core.pack.bedrock.output;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.bedrock.BedrockPackLayout;
import net.momirealms.craftengine.core.pack.bedrock.BedrockFormatVersions;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.ResourcePackUtils;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

final class BedrockDisplaySharing {
    private BedrockDisplaySharing() {
    }

    static boolean share(Path root, JsonObject entity, BedrockDisplayPartitions partitions) throws IOException {
        JsonObject description = entity.getAsJsonObject("minecraft:client_entity").getAsJsonObject("description");
        if (!description.has("identifier") || !(BedrockPackLayout.ID_PREFIX + "item_display").equals(description.get("identifier").getAsString())) {
            return false;
        }
        BedrockDisplayPartitions.Renderer renderer = partitions.takeRenderer();
        if (renderer == null) {
            return false;
        }
        Map<String, String> aliases = new HashMap<>();
        collectAliases(description.getAsJsonObject("geometry"), "Geometry.", "empty", aliases);
        collectAliases(description.getAsJsonObject("textures"), "Texture.", "default", aliases);
        List<BedrockDisplayPartitions.Part> parts = partitions.split(description, renderer, aliases);
        JsonObject controllers = new JsonObject();
        if (renderer.render(parts, controllers, aliases)) {
            writeNeutralPose(root);
        }
        ResourcePackUtils.writeBedrockJson(BedrockFormatVersions.RENDER_CONTROLLER, "render_controllers", controllers, root.resolve("render_controllers/item_display.json"));
        if (parts.size() > 1) {
            JsonObject client = entity.getAsJsonObject("minecraft:client_entity");
            for (int i = 1; i < parts.size(); i++) {
                client.add("description", parts.get(i).description());
                GsonHelper.writeJsonFile(entity, root.resolve("entity/item_display_" + i + ".entity.json"));
            }
            client.add("description", parts.getFirst().description());
        }
        return true;
    }

    private static void writeNeutralPose(Path root) throws IOException {
        Path file = root.resolve("animations/item_display.animation.json");
        JsonObject document = GsonHelper.readJsonObjectFromFile(file);
        JsonObject animations = document.getAsJsonObject("animations");
        JsonObject pose = animations.getAsJsonObject("animation.item_display.pose").deepCopy();
        JsonObject bones = pose.getAsJsonObject("bones");
        bones.getAsJsonObject("model_x").remove("position");
        bones.getAsJsonObject("model_z").remove("scale");
        animations.add("animation.item_display.pose_neutral", pose);
        GsonHelper.writeJsonFile(document, file);
    }

    private static void collectAliases(JsonObject names, String prefix, String reserved, Map<String, String> aliases) {
        Map<String, String> targets = new HashMap<>();
        targets.put(names.get(reserved).getAsString(), reserved);
        Iterator<Map.Entry<String, JsonElement>> iterator = names.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, JsonElement> entry = iterator.next();
            String name = entry.getKey();
            String existing = targets.putIfAbsent(entry.getValue().getAsString(), name);
            if (existing != null && !name.equals(existing)) {
                aliases.put(prefix + name, prefix + existing);
                iterator.remove();
            }
        }
    }
}
