package net.momirealms.craftengine.core.pack.bedrock.gui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.bedrock.text.BetterHudFrame;
import net.momirealms.craftengine.bedrock.text.BetterHudMapping;
import net.momirealms.craftengine.core.pack.bedrock.hud.BetterHudPack;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.ImageUtils;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Locale;

import static net.momirealms.craftengine.core.pack.bedrock.gui.BedrockTitleLayers.bind;
import static net.momirealms.craftengine.core.pack.bedrock.gui.BedrockTitleLayers.fromControl;
import static net.momirealms.craftengine.core.util.GsonHelper.createObject;

final class BedrockBetterHud {
    private static final String TEXTURES = "textures/ce_hud/";
    private static final String HOST = "ce_better_hud";

    private BedrockBetterHud() {
    }

    static JsonObject write(Path root, BetterHudPack pack) throws IOException {
        for (int i = 0; i < pack.textures().size(); i++) {
            String texture = TEXTURES + String.format(Locale.ROOT, "%04d.png", i);
            ImageUtils.writePng(pack.textures().get(i), root.resolve(texture));
        }
        JsonObject metadata = new JsonObject();
        metadata.addProperty("namespace", pack.namespace());
        metadata.addProperty("prefix", pack.prefix());
        if (pack.mapping() != null) {
            metadata.addProperty("mapping", Base64.getEncoder().encodeToString(pack.mapping().encode()));
        } else {
            metadata.addProperty("default_font", pack.defaultFont());
        }
        return metadata;
    }

    static String matches(BetterHudPack pack) {
        return "(('%." + BetterHudFrame.PREFIX_BYTES + "s' * #ce_display) = '" + pack.prefix() + "')";
    }

    static JsonObject panel(JsonObject hud, BetterHudPack pack, String titleHost) {
        JsonObject panel = new JsonObject();
        panel.addProperty("type", "panel");
        JsonArray bindings = new JsonArray();
        bindings.add(fromControl(titleHost, "#ce_display", "#ce_display"));
        bind(bindings, matches(pack), "#visible");
        panel.add("bindings", bindings);
        JsonArray controls = new JsonArray();
        for (int i = 0; i < pack.slots().size(); i++) {
            controls.add(createObject("ce_hud_slot_" + i, slot(pack.slots().get(i), i)));
        }
        BetterHudMapping mapping = pack.mapping();
        if (mapping != null) {
            for (int i = 0; i < mapping.groups().size(); i++) {
                controls.add(group(hud, mapping, i));
            }
        }
        panel.add("controls", controls);
        return createObject(HOST, panel);
    }

    private static JsonObject group(JsonObject hud, BetterHudMapping mapping, int index) {
        BetterHudMapping.Group group = mapping.groups().get(index);
        String name = "ce_hud_group_" + index;
        String template = name + "_entry";
        JsonObject factory = new JsonObject();
        factory.addProperty("name", name + "_factory");
        factory.addProperty("control_name", "hud." + template);
        factory.addProperty("max_children_size", BetterHudFrame.MAX_DYNAMIC_SLOTS);
        JsonObject stack = topLeft("stack_panel");
        stack.add("size", GsonHelper.createArray(0, 0));
        stack.add("offset", offset(group.guiX(), group.guiY()));
        stack.addProperty("layer", group.layer());
        stack.addProperty("orientation", "horizontal");
        stack.addProperty("collection_name", name);
        stack.add("factory", factory);
        int header = BetterHudFrame.PREFIX_BYTES + index * BetterHudMapping.GROUP_BYTES;
        JsonArray counts = new JsonArray();
        counts.add(fromControl(HOST, "(" + slice("#ce_display", header + 4, header + 8, "") + " + 0)", "#collection_length"));
        stack.add("bindings", counts);

        JsonArray bindings = BedrockTitleLayers.collectionBindings(name);
        bindings.add(fromControl(HOST, "#ce_display", "#ce_payload"));
        int start = BetterHudFrame.PREFIX_BYTES + mapping.groups().size() * BetterHudMapping.GROUP_BYTES;
        bind(bindings, "(" + slice("#ce_payload", header, header + 4, "") + " + 0)", "#ce_first");
        bind(bindings, "(((#ce_first + #ce_collection_index) * " + BetterHudFrame.SLOT_BYTES + ") + " + start + ")", "#ce_pos");
        String before = "(('%.' + #ce_pos + 's') * #ce_payload)";
        String through = "(('%.' + (#ce_pos + " + BetterHudFrame.SLOT_BYTES + ") + 's') * #ce_payload)";
        bind(bindings, "(('!^' + " + through + ") - ('^' + " + before + "))", "#ce_slot");
        JsonObject origin = origin(group.image(), group.scale(), group.opacity(), bindings, true);
        JsonObject entry = topLeft("panel");
        entry.add("size", GsonHelper.createArray(0, 0));
        JsonArray children = new JsonArray(1);
        children.add(createObject("origin", origin));
        entry.add("controls", children);
        hud.add(template, entry);
        return createObject(name, stack);
    }

    private static JsonArray offset(double x, double y) {
        JsonArray offset = new JsonArray(2);
        offset.add(x + "%");
        offset.add(y + "%");
        return offset;
    }

    private static JsonObject slot(BetterHudPack.Slot slot, int index) {
        JsonArray bindings = new JsonArray();
        int start = BetterHudFrame.PREFIX_BYTES + index * BetterHudFrame.SLOT_BYTES;
        // 基岩版会把纯数字截取结果转为数值。保留 ! 避免贴图编号丢失前导零。
        bindings.add(fromControl(HOST, slice("#ce_display", start, start + BetterHudFrame.SLOT_BYTES, "!"), "#ce_slot"));
        JsonObject origin = origin(slot.image(), slot.scale(), slot.opacity(), bindings, false);
        origin.add("offset", offset(slot.guiX(), slot.guiY()));
        origin.addProperty("layer", slot.layer());
        return origin;
    }

    private static JsonObject origin(boolean image, double scale, double opacity, JsonArray bindings, boolean dynamic) {
        // 锚点偏移和尺寸以父控件大小为单位。用 1×1 的原点把它们转换为像素。
        JsonObject origin = topLeft("panel");
        origin.add("size", GsonHelper.createArray(1, 1));
        JsonObject element = topLeft(image ? "image" : "label");
        element.addProperty("use_anchored_offset", true);
        element.addProperty("alpha", opacity);
        JsonObject properties = new JsonObject();
        properties.addProperty("#anchored_offset_value_x", 0.0);
        properties.addProperty("#anchored_offset_value_y", 0.0);
        bind(bindings, "(" + field(0, 4) + " + 0)", "#ce_x");
        bind(bindings, "(#ce_x > 0)", "#visible");
        bind(bindings, "(#ce_x - " + BetterHudFrame.BIAS + ")", "#anchored_offset_value_x");
        bind(bindings, "(" + field(4, 8) + " + 0 - " + BetterHudFrame.BIAS + ")", "#anchored_offset_value_y");
        if (image) {
            element.add("size", GsonHelper.createArray(1, 1));
            properties.addProperty("#size_binding_x", 0.0);
            properties.addProperty("#size_binding_y", 0.0);
            bind(bindings, "(" + field(8, 12) + " + 0)", "#size_binding_x");
            bind(bindings, "(" + field(12, 16) + " + 0)", "#size_binding_y");
            bind(bindings, field(16, 20, TEXTURES), "#texture");
        } else {
            element.addProperty("text", "#text");
            element.addProperty("localize", false);
            element.addProperty("shadow", true);
            element.addProperty("font_scale_factor", scale);
            if (!dynamic) {
                bindings.add(fromControl(HOST, "#ce_display", "#ce_payload"));
            }
            bind(bindings, "(" + field(8, 13) + " + 0)", "#ce_start");
            bind(bindings, "(" + field(13, 18) + " + 0)", "#ce_end");
            bind(bindings, "(('§r^' + (('%.' + #ce_end + 's') * #ce_payload)) - ('^' + (('%.' + #ce_start + 's') * #ce_payload)))", "#text");
        }
        element.add("property_bag", properties);
        element.add("bindings", bindings);
        JsonArray children = new JsonArray(1);
        children.add(createObject("content", element));
        origin.add("controls", children);
        return origin;
    }

    private static JsonObject topLeft(String type) {
        JsonObject object = new JsonObject();
        object.addProperty("type", type);
        object.addProperty("anchor_from", "top_left");
        object.addProperty("anchor_to", "top_left");
        return object;
    }

    private static String field(int start, int end) {
        return field(start, end, "");
    }

    private static String field(int start, int end, String prefix) {
        return slice("#ce_slot", start + 1, end + 1, prefix);
    }

    private static String slice(String property, int start, int end, String prefix) {
        return "(('" + prefix + "^' + ('%." + end + "s' * " + property + ")) - ('^' + ('%." + start + "s' * " + property + ")))";
    }
}
