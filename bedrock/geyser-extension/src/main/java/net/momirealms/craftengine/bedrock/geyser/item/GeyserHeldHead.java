package net.momirealms.craftengine.bedrock.geyser.item;

import com.google.gson.JsonObject;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;

import static net.momirealms.craftengine.bedrock.BedrockPackLayout.*;

record GeyserHeldHead(String model, String material, JsonObject description, JsonObject resources, boolean dynamicGui) {
    static GeyserHeldHead read(JsonObject variant) {
        JsonObject resources = variant.getAsJsonObject(RESOURCES);
        if ((!resources.has(DISPLAY_BLOCK) || resources.has(DYE_COLOR)) && !resources.has(ICON)) {
            resources = resources.deepCopy();
            resources.add(ICON, variant.get(BEDROCK_IDENTIFIER));
        }
        String model = variant.get(HELD_HEAD_MODEL).getAsString();
        String material = variant.get(HELD_HEAD_MATERIAL).getAsString();
        return new GeyserHeldHead(model, material, variant.getAsJsonObject(HELD_ATTACHABLE), resources, variant.has(HEAD_MODEL));
    }

    byte[] attachable(String identifier, @Nullable String texture) {
        // 只复制会变动的两层，动画、渲染控制器和几何继续引用主包中的定义。
        JsonObject body = new JsonObject();
        body.asMap().putAll(this.description.asMap());
        body.addProperty("identifier", identifier);
        if (texture != null) {
            JsonObject textures = body.getAsJsonObject("textures").deepCopy();
            textures.addProperty(this.material, texture);
            body.add("textures", textures);
        }
        JsonObject attachable = new JsonObject();
        attachable.add("description", body);
        JsonObject root = new JsonObject();
        root.addProperty("format_version", "1.20.60");
        root.add("minecraft:attachable", attachable);
        return root.toString().getBytes(StandardCharsets.UTF_8);
    }
}
