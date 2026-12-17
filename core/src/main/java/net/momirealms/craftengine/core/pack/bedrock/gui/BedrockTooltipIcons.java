package net.momirealms.craftengine.core.pack.bedrock.gui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.bedrock.text.BedrockTooltip;
import net.momirealms.craftengine.bedrock.text.GuiGlyphImage;
import net.momirealms.craftengine.core.util.GsonHelper;

import static net.momirealms.craftengine.core.pack.bedrock.gui.BedrockTitleLayers.bind;
import static net.momirealms.craftengine.core.pack.bedrock.gui.BedrockTitleLayers.fromSibling;

final class BedrockTooltipIcons {
    private static final String DIGITS = "'!|0123456789abcdefghijklmnopqrstuvwxyz'";

    private BedrockTooltipIcons() {
    }

    static void bindPrefix(JsonArray text, String numericPrefix) {
        // 原有前缀在 8 个颜色码后直接复位。带图的前缀再写入一位数量和定长记录。
        bind(text, "((#ce_raw - (#ce_header + '§r')) = #ce_raw)", "#ce_extended");
        bind(text, numericPrefix, "#ce_prefix");
        bind(text, "(24 + (#ce_extended * 3))", "#ce_start");
        String count = "(('%.' + #ce_start + 's') * #ce_prefix)";
        bind(text, "(0 + (" + count + " - #ce_header - '§'))", "#ce_count");
        bind(text, "(#ce_start + (#ce_count * " + (3 * BedrockTooltip.ICON_DIGITS) + "))", "#ce_end");
        bind(text, "(('%.' + #ce_end + 's') * #ce_prefix)", "#ce_hidden");
    }

    static JsonObject layer(JsonArray data) {
        // 绑定的尺寸和偏移会乘以父控件尺寸。将 1px 原点挂在标签下，避免图片再次计入边框的内容尺寸。
        JsonObject origin = new JsonObject();
        origin.addProperty("type", "panel");
        origin.addProperty("anchor_from", "top_left");
        origin.addProperty("anchor_to", "top_left");
        origin.add("size", GsonHelper.createArray(1, 1));
        JsonObject info = new JsonObject();
        info.addProperty("type", "panel");
        info.add("size", GsonHelper.createArray(0, 0));
        info.add("bindings", data);
        JsonArray controls = new JsonArray(BedrockTooltip.MAX_IMAGES + 1);
        controls.add(GsonHelper.createObject("info", info));
        for (int i = 0; i < BedrockTooltip.MAX_IMAGES; i++) {
            JsonObject slot = new JsonObject();
            slot.addProperty("$ce_icon_index", i);
            slot.addProperty("$ce_start", 10 + i * BedrockTooltip.ICON_DIGITS);
            slot.addProperty("$ce_end", 10 + (i + 1) * BedrockTooltip.ICON_DIGITS);
            controls.add(GsonHelper.createObject("icon_" + i + "@common.ce_tooltip_icon", slot));
        }
        origin.add("controls", controls);
        return origin;
    }

    static JsonObject template() {
        JsonObject image = new JsonObject();
        image.addProperty("type", "image");
        image.addProperty("texture", "#texture");
        image.addProperty("anchor_from", "top_left");
        image.addProperty("anchor_to", "top_left");
        image.addProperty("visible", false);
        image.addProperty("keep_ratio", false);
        image.addProperty("layer", 2);
        image.addProperty("use_anchored_offset", true);
        image.add("size", GsonHelper.createArray(1, 1));
        JsonObject properties = new JsonObject();
        for (String property : new String[]{"#anchored_offset_value_x", "#anchored_offset_value_y", "#size_binding_x", "#size_binding_y"}) {
            properties.addProperty(property, 0.0);
        }
        image.add("property_bag", properties);
        JsonArray bindings = new JsonArray();
        bindings.add(fromSibling("info", "(#ce_count > $ce_icon_index)", "#visible"));
        bindings.add(fromSibling("info", "#ce_icons", "#ce_icons"));
        String before = "(('%.' + $ce_start + 's') * #ce_icons)";
        String through = "(('%.' + $ce_end + 's') * #ce_icons)";
        bind(bindings, "(('!^' + " + through + ") - ('^' + " + before + "))", "#ce_icon");
        bind(bindings, "(" + field(0, 4) + " - " + BedrockTooltip.OFFSET_BIAS + ")", "#anchored_offset_value_x");
        bind(bindings, "(" + field(4, 8) + " - " + BedrockTooltip.OFFSET_BIAS + ")", "#anchored_offset_value_y");
        bind(bindings, field(8, 12), "#size_binding_x");
        bind(bindings, field(12, 16), "#size_binding_y");
        StringBuilder path = new StringBuilder("('").append(GuiGlyphImage.DIRECTORY).append("/'");
        for (int i = 0; i < BedrockTooltip.NAME_LENGTH; i++) {
            String digit = "#ce_digit_" + i;
            bind(bindings, field(16 + i * 2, 18 + i * 2), digit);
            String head = "(('%.' + (" + digit + " + 2) + 's') * " + DIGITS + ")";
            String tail = "(('%.' + (" + digit + " + 1) + 's') * " + DIGITS + ")";
            bind(bindings, "(" + head + " - " + tail + ")", "#ce_char_" + i);
            path.append(" + #ce_char_").append(i);
        }
        bind(bindings, "(" + path + ") - '|')", "#ce_path");
        for (int i = 1; i < bindings.size(); i++) {
            bindings.get(i).getAsJsonObject().addProperty("binding_condition", "always_when_visible");
        }
        bind(bindings, "#ce_path", "#texture").addProperty("binding_condition", "visible");
        image.add("bindings", bindings);
        return image;
    }

    private static String field(int start, int end) {
        return "((('%." + (end + 1) + "s' * #ce_icon) - ('%." + (start + 1) + "s' * #ce_icon)) + 0)";
    }
}
