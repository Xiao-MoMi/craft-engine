package net.momirealms.craftengine.bedrock.geyser.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.momirealms.craftengine.bedrock.text.BedrockHeadPortrait;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;

final class GeyserContainerPortraits {
    private static final JsonObject LAYER = JsonParser.parseString("""
            {"type":"panel","property_bag":{"#ce_aux":0},"bindings":[
                {"binding_type":"collection","binding_collection_name":"$item_collection_name","binding_name":"#item_id_aux","binding_name_override":"#ce_aux"},
                {"binding_type":"view","source_property_name":"(#ce_aux / 65536)","target_property_name":"#ce_id"}
            ]}
            """).getAsJsonObject();

    private GeyserContainerPortraits() {
    }

    static void apply(JsonObject common, SortedMap<Integer, BedrockHeadPortrait> models) {
        JsonObject container = new JsonObject();
        container.addProperty("$item_renderer|default", "common.ce_container_icon");
        common.add("container_item", container);
        JsonObject pocket = common.getAsJsonObject("ce_pocket_block_slot").getAsJsonArray("controls").get(1).getAsJsonObject();
        pocket.add("icon@common.ce_container_icon", pocket.remove("icon@common.item_renderer"));

        // 按运行时 ID 顺序合并同一布局的模型，每种尺寸和偏移只生成一个头像控件。
        List<String> all = new ArrayList<>(models.size());
        Map<BedrockHeadPortrait, List<String>> layouts = new LinkedHashMap<>();
        models.forEach((id, portrait) -> {
            String match = "(#ce_id = " + id + ")";
            all.add(match);
            layouts.computeIfAbsent(portrait, key -> new ArrayList<>()).add(match);
        });

        JsonObject icon = new JsonObject();
        icon.addProperty("type", "panel");
        JsonArray controls = new JsonArray(layouts.size() + 1);
        JsonObject vanilla = layer(controls, "vanilla", "(not " + condition(all) + ")");
        vanilla.add("controls", JsonParser.parseString("""
                [{"icon@common.item_renderer":{"layer":0}}]
                """));
        layouts.forEach((portrait, matches) -> portrait.applyToSlot(layer(controls, "head_" + controls.size(), condition(matches))));
        icon.add("controls", controls);
        common.add("ce_container_icon", icon);
    }

    private static String condition(List<String> matches) {
        return matches.size() == 1 ? matches.getFirst() : "(" + String.join(" or ", matches) + ")";
    }

    private static JsonObject layer(JsonArray controls, String name, String condition) {
        JsonObject panel = LAYER.deepCopy();
        JsonObject visible = new JsonObject();
        visible.addProperty("binding_type", "view");
        visible.addProperty("target_property_name", "#visible");
        visible.addProperty("source_property_name", condition);
        panel.getAsJsonArray("bindings").add(visible);
        JsonObject child = new JsonObject();
        child.add(name, panel);
        controls.add(child);
        return panel;
    }
}
