package net.momirealms.craftengine.bedrock.geyser.item;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;

import static net.momirealms.craftengine.bedrock.BedrockPackLayout.*;

record GeyserHeldHead(String model, JsonObject resources, boolean dynamicGui, String prefix, String fallback) {
    static GeyserHeldHead read(JsonObject variant) {
        JsonObject resources = variant.getAsJsonObject(RESOURCES);
        if ((!resources.has(DISPLAY_BLOCK) || resources.has(DYE_COLOR)) && !resources.has(ICON)) {
            resources = resources.deepCopy();
            resources.add(ICON, variant.get(BEDROCK_IDENTIFIER));
        }
        String model = variant.get(HELD_HEAD_MODEL).getAsString();
        String material = variant.get(HELD_HEAD_MATERIAL).getAsString();
        // 固定字段只编码一次。每个皮肤只需追加对应的材质路径和物品 ID。
        JsonObject body = new JsonObject();
        body.asMap().putAll(variant.getAsJsonObject(HELD_ATTACHABLE).asMap());
        JsonObject textures = body.remove("textures").getAsJsonObject().deepCopy();
        String fallback = textures.remove(material).toString();
        String prefix = "{\"format_version\":\"1.20.60\",\"minecraft:attachable\":{\"description\":{"
                + fields(body) + "\"textures\":{" + fields(textures) + new JsonPrimitive(material) + ':';
        return new GeyserHeldHead(model, resources, variant.has(HEAD_MODEL), prefix, fallback);
    }

    private static String fields(JsonObject object) {
        if (object.isEmpty()) {
            return "";
        }
        String json = object.toString();
        return json.substring(1, json.length() - 1) + ',';
    }

    byte[] attachable(String identifier, @Nullable String texture) {
        String path = texture == null ? this.fallback : '"' + texture + '"';
        return (this.prefix + path + "},\"identifier\":\"" + identifier + "\"}}}").getBytes(StandardCharsets.UTF_8);
    }
}
