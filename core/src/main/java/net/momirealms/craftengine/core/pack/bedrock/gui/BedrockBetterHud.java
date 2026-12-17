package net.momirealms.craftengine.core.pack.bedrock.gui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.bedrock.text.BetterHudFrame;
import net.momirealms.craftengine.bedrock.text.BetterHudMapping;
import net.momirealms.craftengine.bedrock.text.BetterHudMapping.Glyph;
import net.momirealms.craftengine.bedrock.text.BetterHudMapping.Kind;
import net.momirealms.craftengine.core.pack.bedrock.hud.BetterHudPack;
import net.momirealms.craftengine.core.pack.bedrock.hud.BetterHudPack.ImageProperties;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.ImageUtils;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;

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
            metadata.addProperty("default_font", pack.fonts().defaultFont());
            metadata.addProperty("space_font", pack.fonts().spaceFont());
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
            ImageProperties[] images = groupImages(mapping);
            int start = BetterHudFrame.PREFIX_BYTES + mapping.groups().size() * BetterHudMapping.GROUP_BYTES;
            if (mapping.groups().size() > 1) {
                // 各实例共享分组表，图片或文字变化时不必从整帧重新提取起点。
                bind(bindings, "('%." + start + "s' * #ce_display)", "#ce_hud_groups");
            }
            for (int i = 0; i < mapping.groups().size(); i++) {
                controls.add(group(hud, mapping.groups().get(i), i, start, images[i]));
            }
        }
        panel.add("controls", controls);
        return createObject(HOST, panel);
    }

    private static ImageProperties[] groupImages(BetterHudMapping mapping) {
        ImageProperties[] images = new ImageProperties[mapping.groups().size()];
        boolean tinted = !mapping.tintOffsets().isEmpty();
        for (Map<Integer, Glyph> font : mapping.fonts().values()) {
            for (Glyph glyph : font.values()) {
                int index = glyph.group();
                if (index < 0 || mapping.groups().get(index).kind() == Kind.TEXT) {
                    continue;
                }
                images[index] = ImageProperties.include(images[index], glyph.width(), glyph.height(), tinted ? -1 : glyph.texture());
            }
        }
        return images;
    }

    private static JsonObject group(JsonObject hud, BetterHudMapping.Group group, int index, int start, @Nullable ImageProperties image) {
        String name = "ce_hud_group_" + index;
        String template = name + "_entry";
        JsonObject factory = new JsonObject();
        factory.addProperty("name", name + "_factory");
        factory.addProperty("control_name", "hud." + template);
        factory.addProperty("max_children_size", BetterHudFrame.MAX_DYNAMIC_SLOTS);
        JsonObject stack = topLeft("stack_panel");
        stack.add("size", GsonHelper.createArray(0, 0));
        stack.add("offset", percentages(group.guiX(), group.guiY()));
        stack.addProperty("layer", group.layer());
        stack.addProperty("orientation", "horizontal");
        stack.addProperty("collection_name", name);
        stack.add("factory", factory);
        int header = BetterHudFrame.PREFIX_BYTES + index * BetterHudMapping.GROUP_BYTES;
        JsonArray counts = new JsonArray();
        // 工厂首次创建子控件时依赖原始帧。若改为监听缓存的表头，进服时可能漏建首批实例。
        counts.add(fromControl(HOST, "(" + slice("#ce_display", header + 4, header + 8, "") + " + 0)", "#collection_length"));
        stack.add("bindings", counts);

        JsonArray bindings = BedrockTitleLayers.collectionBindings(name);
        bindings.add(fromControl(HOST, "#ce_display", "#ce_payload"));
        if (index == 0) {
            bind(bindings, "((#ce_collection_index * " + BetterHudFrame.SLOT_BYTES + ") + " + start + ")", "#ce_pos");
        } else {
            String first = "(" + slice("#ce_hud_groups", header, header + 4, "") + " + 0)";
            bindings.add(fromControl(HOST, first, "#ce_first"));
            bind(bindings, "(((#ce_first + #ce_collection_index) * " + BetterHudFrame.SLOT_BYTES + ") + " + start + ")", "#ce_pos");
        }
        String before = "(('%.' + #ce_pos + 's') * #ce_payload)";
        String through = "(('%.' + (#ce_pos + " + BetterHudFrame.SLOT_BYTES + ") + 's') * #ce_payload)";
        bind(bindings, "(('!^' + " + through + ") - ('^' + " + before + "))", "#ce_slot");
        JsonObject origin = origin(
                group.kind(),
                group.scale(),
                group.opacity(),
                bindings,
                true,
                image
        );
        JsonObject entry = topLeft("panel");
        entry.add("size", GsonHelper.createArray(0, 0));
        JsonArray children = new JsonArray(1);
        children.add(createObject("origin", origin));
        entry.add("controls", children);
        hud.add(template, entry);
        return createObject(name, stack);
    }

    private static JsonArray percentages(double x, double y) {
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
        JsonObject origin = origin(
                slot.kind(),
                slot.scale(),
                slot.opacity(),
                bindings,
                false,
                slot.image()
        );
        origin.add("offset", percentages(slot.guiX(), slot.guiY()));
        origin.addProperty("layer", slot.layer());
        return origin;
    }

    private static JsonObject origin(
            Kind kind,
            double scale,
            double opacity,
            JsonArray bindings,
            boolean dynamic,
            @Nullable ImageProperties image
    ) {
        // 锚点偏移和尺寸以父控件大小为单位。用 1×1 的原点把它们转换为像素。
        JsonObject origin = topLeft("panel");
        origin.add("size", GsonHelper.createArray(1, 1));
        JsonObject element = topLeft(switch (kind) {
            case IMAGE -> "image";
            case TEXT -> "label";
            case HEAD -> "panel";
        });
        element.addProperty("use_anchored_offset", true);
        element.addProperty("alpha", opacity);
        JsonObject properties = new JsonObject();
        properties.addProperty("#anchored_offset_value_x", 0.0);
        properties.addProperty("#anchored_offset_value_y", 0.0);
        bind(bindings, "(" + field(0, 4) + " + 0)", "#ce_x");
        bind(bindings, "(#ce_x > 0)", "#visible");
        bind(bindings, "(#ce_x - " + BetterHudFrame.BIAS + ")", "#anchored_offset_value_x");
        bind(bindings, "(" + field(4, 8) + " + 0 - " + BetterHudFrame.BIAS + ")", "#anchored_offset_value_y");
        if (kind != Kind.TEXT) {
            int width = image == null ? 0 : image.width();
            int height = image == null ? 0 : image.height();
            element.add("size", GsonHelper.createArray(Math.max(1, width), Math.max(1, height)));
            if (width == 0) {
                properties.addProperty("#size_binding_x", 0.0);
                bind(bindings, "(" + field(8, 12) + " + 0)", "#size_binding_x");
            }
            if (height == 0) {
                properties.addProperty("#size_binding_y", 0.0);
                bind(bindings, "(" + field(12, 16) + " + 0)", "#size_binding_y");
            }
            if (kind == Kind.HEAD) {
                portrait(element);
            } else {
                element.addProperty("keep_ratio", false);
                if (image != null && image.texture() >= 0) {
                    element.addProperty("texture", TEXTURES + String.format(Locale.ROOT, "%04d", image.texture()));
                } else {
                    bind(bindings, field(16, 20, TEXTURES), "#texture").addProperty("binding_condition", "visible");
                }
            }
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
            String text = "(('§r^' + (('%.' + #ce_end + 's') * #ce_payload)) - ('^' + (('%.' + #ce_start + 's') * #ce_payload)))";
            bind(bindings, text, "#text").addProperty("binding_condition", "visible");
        }
        element.add("property_bag", properties);
        element.add("bindings", bindings);
        JsonArray children = new JsonArray(1);
        children.add(createObject("content", element));
        origin.add("controls", children);
        return origin;
    }

    private static void portrait(JsonObject panel) {
        // 以裁切容器为基准缩放模型。模型保持居中锚点，不影响原版纸娃娃控件。
        JsonObject model = new JsonObject();
        model.addProperty("type", "custom");
        model.addProperty("renderer", "paper_doll_renderer");
        model.add("size", percentages(270, 738));
        model.add("offset", percentages(-3, 51));
        JsonArray controls = new JsonArray(1);
        controls.add(createObject("portrait", model));
        panel.addProperty("clips_children", true);
        panel.addProperty("propagate_alpha", true);
        panel.add("controls", controls);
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
