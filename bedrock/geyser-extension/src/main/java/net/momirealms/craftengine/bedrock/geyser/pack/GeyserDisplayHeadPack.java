package net.momirealms.craftengine.bedrock.geyser.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.bedrock.BedrockPackLayout;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

final class GeyserDisplayHeadPack {
    private GeyserDisplayHeadPack() {
    }

    static void write(JsonObject entity, JsonObject controllers, List<String> skins, Map<String, byte[]> files) {
        JsonObject description = entity.getAsJsonObject("minecraft:client_entity").getAsJsonObject("description");
        JsonObject textures = description.asMap().computeIfAbsent("textures", key -> new JsonObject()).getAsJsonObject();
        JsonArray names = new JsonArray(skins.size() + 1);
        textures.addProperty("h0", BedrockPackLayout.VIEWER_HEAD_TEXTURE);
        names.add("Texture.h0");
        for (int i = 0; i < skins.size(); i++) {
            String name = "h" + (i + 1);
            textures.addProperty(name, skins.get(i));
            names.add("Texture." + name);
        }

        JsonObject lookup = new JsonObject();
        lookup.add("array.ce_heads", names);
        JsonArray selected = new JsonArray(1);
        selected.add("array.ce_heads[v.ce_variant - 1]");
        for (JsonElement value : controllers.asMap().values()) {
            JsonObject controller = value.getAsJsonObject();
            JsonObject arrays = controller.asMap().computeIfAbsent("arrays", key -> new JsonObject()).getAsJsonObject();
            arrays.add("textures", lookup);
            controller.add("textures", selected);
        }

        JsonObject document = new JsonObject();
        document.addProperty("format_version", "1.10.0");
        document.add("render_controllers", controllers);
        files.put("entity/ce/item_display_head.entity.json", entity.toString().getBytes(StandardCharsets.UTF_8));
        files.put("render_controllers/ce/item_display_head.render_controllers.json", document.toString().getBytes(StandardCharsets.UTF_8));
    }
}
