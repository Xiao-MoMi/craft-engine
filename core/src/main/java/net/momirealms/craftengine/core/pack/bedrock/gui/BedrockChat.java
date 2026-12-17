package net.momirealms.craftengine.core.pack.bedrock.gui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.bedrock.text.ChatImages;
import net.momirealms.craftengine.bedrock.text.InlineIcon;
import net.momirealms.craftengine.core.util.GsonHelper;

import java.io.IOException;
import java.nio.file.Path;

import static net.momirealms.craftengine.core.pack.bedrock.gui.BedrockTitleLayers.bind;
import static net.momirealms.craftengine.core.pack.bedrock.gui.BedrockTitleLayers.fromControl;
import static net.momirealms.craftengine.core.util.GsonHelper.createArray;
import static net.momirealms.craftengine.core.util.GsonHelper.createObject;

final class BedrockChat {
    private static final int MARKER_DIGITS = ChatImages.MARKER.length() / 2;
    private static final String ICONS = "ce_chat_icons";
    private static final int HEADER_LENGTH = 1 + MARKER_DIGITS + InlineIcon.COUNT_DIGITS;

    private BedrockChat() {
    }

    static void write(Path ui, JsonObject hud, boolean images) throws IOException {
        JsonObject chat = new JsonObject();
        chat.addProperty("namespace", "chat");
        if (images) {
            hud.add("ce_chat_icon", BedrockInlineIcons.template(ICONS, HEADER_LENGTH, false));
            chat.add("ce_chat_icon", BedrockInlineIcons.template(ICONS, HEADER_LENGTH, false));
        }
        // 保留原版消息工厂、滚动、朗读和淡出。chat_label 还被字幕使用，仅修改聊天行内的实例。
        JsonObject background = new JsonObject();
        background.addProperty("type", "image");
        background.addProperty("texture", "textures/ui/Black");
        background.addProperty("alpha", "$chat_background_opacity");
        background.add("size", createArray("100%", "100%c"));
        background.add("anims", createArray("@hud.anim_chat_bg_wait"));
        JsonArray controls = new JsonArray(1);
        controls.add(createObject("ce_chat_line@hud.chat_label", label(true, images)));
        background.add("controls", controls);
        hud.add("chat_grid_item", replace("chat_background", createObject("chat_background", background)));
        chat.add("messages_text", replace("text", createObject("ce_chat_line", label(false, images))));
        GsonHelper.writeJsonFile(chat, ui.resolve("chat_screen.json"));
    }

    private static JsonObject replace(String name, JsonObject value) {
        JsonObject change = new JsonObject();
        change.addProperty("array_name", "controls");
        change.addProperty("operation", "replace");
        change.addProperty("control_name", name);
        change.add("value", value);
        JsonArray modifications = new JsonArray(1);
        modifications.add(change);
        return createObject("modifications", modifications);
    }

    private static JsonObject label(boolean hud, boolean images) {
        JsonObject label = new JsonObject();
        if (hud) {
            label.addProperty("anchor_from", "top_left");
            label.addProperty("anchor_to", "top_left");
            label.add("offset", createArray(2, 0));
            label.addProperty("propagate_alpha", true);
        } else {
            label.addProperty("type", "label");
            label.addProperty("text", "#text");
            label.addProperty("text_tts", "#text_tts");
            label.addProperty("color", "$chat_text_color");
            label.addProperty("enable_profanity_filter", true);
            label.addProperty("localize", false);
        }
        label.add("size", createArray(hud ? "100% - 5px" : "100% - 3px", "default"));
        label.addProperty("font_type", "default");
        label.addProperty("font_scale_factor", 1.0);
        label.addProperty("line_padding", "$chat_line_spacing");
        if (images) {
            JsonArray children = new JsonArray(1);
            String template = hud ? "hud.ce_chat_icon" : "chat.ce_chat_icon";
            children.add(BedrockInlineIcons.layer(data(), ICONS, template, false));
            label.add("controls", children);
        }
        return label;
    }

    private static JsonArray data() {
        JsonArray bindings = new JsonArray();
        JsonObject source = fromControl("ce_chat_line", "#text", "#ce_raw");
        source.addProperty("resolve_ancestor_scope", true);
        bindings.add(source);
        // Geyser 在每个颜色码前补入 §r。仅解析有限长的头部，保留正文原有的颜色和过滤设置。
        int bytes = 6 * (MARKER_DIGITS + InlineIcon.COUNT_DIGITS + InlineIcon.MAX_IMAGES * InlineIcon.ICON_DIGITS);
        bind(bindings, "(('%." + bytes + "s' * #ce_raw) - '§r')", "#ce_head");
        String marker = "('%." + (3 * MARKER_DIGITS) + "s' * #ce_head)";
        bind(bindings, "(" + marker + " = '" + ChatImages.MARKER + "')", "#ce_image_line");
        bind(bindings, "(('^' + #ce_head) - '§')", "#ce_icons");
        String count = "(('%." + HEADER_LENGTH + "s' * #ce_icons) - ('%." + (HEADER_LENGTH - InlineIcon.COUNT_DIGITS) + "s' * #ce_icons))";
        bind(bindings, "(#ce_image_line * (0 + " + count + "))", "#ce_count");
        return bindings;
    }
}
