package net.momirealms.craftengine.core.pack.bedrock.gui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.bedrock.text.BedrockTooltip;
import net.momirealms.craftengine.bedrock.text.GuiGlyphImage;
import net.momirealms.craftengine.bedrock.text.InlineIcon;
import net.momirealms.craftengine.core.util.GsonHelper;

import static net.momirealms.craftengine.core.pack.bedrock.gui.BedrockTitleLayers.*;

final class BedrockInlineIcons {
    private static final String DIGITS = "'!|0123456789abcdefghijklmnopqrstuvwxyz'";

    private BedrockInlineIcons() {
    }

    static JsonObject layer(JsonArray data, String collection, String template, boolean tooltip) {
        JsonObject factory = new JsonObject();
        factory.addProperty("name", collection + "_factory");
        factory.addProperty("control_name", template);
        factory.addProperty("max_children_size", InlineIcon.MAX_IMAGES);
        // 每条消息和每个物品槽独立维护图片集合。物品提示用标签高度定位 Lore 的底边。
        JsonObject panel = new JsonObject();
        panel.addProperty("type", "collection_panel");
        panel.addProperty("anchor_from", "top_left");
        panel.addProperty("anchor_to", "top_left");
        panel.add("size", tooltip ? GsonHelper.createArray("1px", "100%") : GsonHelper.createArray(1, 1));
        panel.addProperty("collection_name", collection);
        panel.add("factory", factory);
        bind(data, "#ce_count", "#collection_length");
        panel.add("bindings", data);
        return GsonHelper.createObject(collection, panel);
    }

    static JsonObject template(String collection, int headerDigits, boolean tooltip) {
        JsonObject image = new JsonObject();
        image.addProperty("type", "image");
        image.addProperty("texture", "#texture");
        image.addProperty("anchor_from", "top_left");
        image.addProperty("anchor_to", "top_left");
        image.addProperty("keep_ratio", false);
        image.addProperty("layer", 2);
        image.addProperty("use_anchored_offset", true);
        image.add("size", GsonHelper.createArray(1, 1));
        JsonObject properties = new JsonObject();
        for (String property : new String[]{"#anchored_offset_value_x", "#anchored_offset_value_y", "#size_binding_x", "#size_binding_y"}) {
            properties.addProperty(property, 0.0);
        }
        image.add("property_bag", properties);
        JsonArray entry = collectionBindings(collection);
        entry.add(ancestor(collection, "#ce_icons"));
        bind(entry, "(" + headerDigits + " + (#ce_collection_index * " + InlineIcon.ICON_DIGITS + "))", "#ce_start");
        String before = "(('%.' + #ce_start + 's') * #ce_icons)";
        String through = "(('%.' + (#ce_start + " + InlineIcon.ICON_DIGITS + ") + 's') * #ce_icons)";
        bind(entry, "(('!^' + " + through + ") - ('^' + " + before + "))", "#ce_icon");
        JsonArray bindings = entry;
        if (tooltip) {
            bindings = new JsonArray();
            bindings.add(ancestor("ce_tooltip_icon", "#ce_icon"));
            bindings.add(ancestor("ce_tooltip_icon", "#ce_shift"));
            bind(bindings, "(" + field(8, 12) + " > 0)", "#visible");
        }
        bind(bindings, "(" + field(0, 4) + " - " + InlineIcon.OFFSET_BIAS + ")", "#anchored_offset_value_x");
        bind(bindings, "(" + field(4, 8) + " - " + InlineIcon.OFFSET_BIAS + (tooltip ? " - #ce_shift" : "") + ")", "#anchored_offset_value_y");
        bind(bindings, field(8, 12), "#size_binding_x");
        bind(bindings, field(12, 16), "#size_binding_y");
        StringBuilder path = new StringBuilder("('").append(GuiGlyphImage.DIRECTORY).append("/'");
        for (int i = 0; i < InlineIcon.NAME_LENGTH; i++) {
            String digit = "#ce_digit_" + i;
            bind(bindings, field(16 + i * 2, 18 + i * 2), digit);
            String head = "(('%.' + (" + digit + " + 2) + 's') * " + DIGITS + ")";
            String tail = "(('%.' + (" + digit + " + 1) + 's') * " + DIGITS + ")";
            bind(bindings, "(" + head + " - " + tail + ")", "#ce_char_" + i);
            path.append(" + #ce_char_").append(i);
        }
        JsonObject texture = bind(bindings, "(" + path + ") - '|')", "#texture");
        image.add("bindings", bindings);
        if (!tooltip) {
            return image;
        }
        texture.addProperty("binding_condition", "visible");
        return tooltipOrigin(collection, entry, image);
    }

    private static JsonObject tooltipOrigin(String collection, JsonArray entry, JsonObject image) {
        // 以标签底边减去服务端预计高度，差值就是原生附加说明占用的高度。名称图片始终从顶边定位。
        entry.add(ancestor(collection, "#ce_name_count"));
        entry.add(ancestor(collection, "#ce_expected"));
        bind(entry, "((#ce_expected > 0) and (not (#ce_collection_index < #ce_name_count)))", "#ce_lore");
        bind(entry, "(1.0 * #ce_lore)", "#anchored_offset_value_y");
        bind(entry, "(#ce_expected * #ce_lore)", "#ce_shift");
        JsonObject origin = new JsonObject();
        origin.addProperty("type", "panel");
        origin.addProperty("anchor_from", "top_left");
        origin.addProperty("anchor_to", "top_left");
        origin.addProperty("use_anchored_offset", true);
        origin.add("size", GsonHelper.createArray(1, 1));
        JsonObject offsets = new JsonObject();
        offsets.addProperty("#anchored_offset_value_y", 0.0);
        origin.add("property_bag", offsets);
        origin.add("bindings", entry);
        JsonArray controls = new JsonArray(2);
        controls.add(GsonHelper.createObject("image", image));
        controls.add(GsonHelper.createObject("text", nameLayer(collection)));
        origin.add("controls", controls);
        return origin;
    }

    private static JsonObject nameLayer(String collection) {
        JsonObject label = new JsonObject();
        label.addProperty("type", "label");
        label.addProperty("text", "#text");
        label.addProperty("localize", false);
        label.addProperty("shadow", true);
        label.addProperty("layer", 2);
        label.addProperty("anchor_from", "top_left");
        label.addProperty("anchor_to", "top_left");
        label.addProperty("use_anchored_offset", true);
        JsonObject properties = new JsonObject();
        properties.addProperty("#anchored_offset_value_x", 0.0);
        properties.addProperty("#anchored_offset_value_y", 0.0);
        label.add("property_bag", properties);
        JsonArray bindings = new JsonArray();
        bindings.add(ancestor("ce_tooltip_icon", "#ce_icon"));
        bindings.add(ancestor(collection, "#ce_valid"));
        bindings.add(ancestor(collection, "#ce_name"));
        bind(bindings, "(#ce_valid and (" + field(8, 12) + " = 0))", "#visible");
        bind(bindings, "(" + field(0, 4) + " - " + InlineIcon.OFFSET_BIAS + ")", "#anchored_offset_value_x");
        bind(bindings, "(" + field(4, 8) + " - " + InlineIcon.OFFSET_BIAS + ")", "#anchored_offset_value_y");
        bind(bindings, field(16, 20), "#ce_skip");
        bind(bindings, field(20, 24), "#ce_take");
        String before = "(('%.' + #ce_skip + 's') * #ce_name)";
        String through = "(('%.' + (#ce_skip + #ce_take) + 's') * #ce_name)";
        String marker = "'" + BedrockTooltip.NAME_END + "'";
        bind(bindings, "((" + marker + " + " + through + ") - (" + marker + " + " + before + "))", "#text");
        label.add("bindings", bindings);
        return label;
    }

    private static JsonObject ancestor(String control, String field) {
        JsonObject binding = fromControl(control, field, field);
        binding.addProperty("resolve_ancestor_scope", true);
        return binding;
    }

    private static String field(int start, int end) {
        return "((('%." + (end + 1) + "s' * #ce_icon) - ('%." + (start + 1) + "s' * #ce_icon)) + 0)";
    }
}
