package net.momirealms.craftengine.core.pack.bedrock.gui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.bedrock.text.ContainerTitleCodec;
import net.momirealms.craftengine.bedrock.text.ContainerTitleLayout;
import net.momirealms.craftengine.bedrock.text.GuiGlyphImage;
import net.momirealms.craftengine.core.util.GsonHelper;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

public final class BedrockTitleLayers {
    static final String LAYER_DATA = "ce_layer_data";
    private static final String ORIGIN = "origin";
    private static final LayerSource SIBLING = new LayerSource(LAYER_DATA, false);
    private static final LayerSource CONTAINER = new LayerSource(ORIGIN, true);

    private BedrockTitleLayers() {
    }

    static JsonObject bind(JsonArray bindings, String expression, String target) {
        JsonObject binding = new JsonObject();
        binding.addProperty("binding_type", "view");
        binding.addProperty("source_property_name", expression);
        binding.addProperty("target_property_name", target);
        bindings.add(binding);
        return binding;
    }

    static JsonArray layerBindings(String collection, String sourceControl) {
        JsonArray bindings = collectionBindings(collection);
        bindings.add(fromControl(sourceControl, "#ce_payload", "#ce_payload"));
        bind(bindings, "(#ce_collection_index * " + ContainerTitleCodec.ENTRY_BYTES + ")", "#ce_entry_start");
        String beforeEntry = "(('%.' + #ce_entry_start + 's') * #ce_payload)";
        String throughEntry = "(('%.' + (#ce_entry_start + " + ContainerTitleCodec.ENTRY_BYTES + ") + 's') * #ce_payload)";
        // 索引表只含 ASCII 格式串。加上表中没有的 ^，让字符串减法只删除开头一次。
        bind(bindings, "(('^' + " + throughEntry + ") - ('^' + " + beforeEntry + "))", "#ce_entry");
        bind(bindings, "('%." + ContainerTitleCodec.FORMAT_BYTES + "s' * #ce_entry)", "#ce_skip");
        bind(bindings, "(('^' + #ce_entry) - ('^' + #ce_skip))", "#ce_take");
        bind(bindings, "(#ce_take * (#ce_payload - (#ce_skip * #ce_payload)))", "#ce_line");
        return bindings;
    }

    static JsonObject fromControl(String control, String source, String target) {
        JsonObject binding = new JsonObject();
        binding.addProperty("binding_type", "view");
        binding.addProperty("source_control_name", control);
        binding.addProperty("source_property_name", source);
        binding.addProperty("target_property_name", target);
        return binding;
    }

    public static boolean hasImages(Path root) {
        return Files.isDirectory(root.resolve(GuiGlyphImage.DIRECTORY));
    }

    public static JsonObject positionedLayer(JsonObject label, JsonArray bindings, boolean topLeft, boolean images) {
        return positionedLayer(
                label,
                bindings,
                1,
                topLeft,
                null,
                images,
                SIBLING
        );
    }

    static JsonObject containerLayer(JsonObject label, JsonArray bindings, boolean images) {
        return positionedLayer(
                label,
                bindings,
                1,
                true,
                null,
                images,
                CONTAINER
        );
    }

    static JsonObject titleLayer(JsonObject label, JsonArray bindings, int scale, JsonObject background, boolean images) {
        JsonObject plain = label.deepCopy();
        JsonArray children = new JsonArray(1);
        children.add(GsonHelper.createObject("background", background));
        plain.add("controls", children);
        return positionedLayer(
                label,
                bindings,
                scale,
                false,
                plain,
                images,
                SIBLING
        );
    }

    private static JsonObject positionedLayer(
            JsonObject label,
            JsonArray bindings,
            int scale,
            boolean topLeft,
            @Nullable JsonObject plain,
            boolean images,
            LayerSource source
    ) {
        int markerEnd = ContainerTitleCodec.POSITION_MARKER_BYTES;
        int xEnd = markerEnd + ContainerTitleCodec.X_BYTES;
        int yEnd = xEnd + ContainerTitleCodec.Y_BYTES;
        bind(bindings, prefix(markerEnd), "#ce_line_marker");
        if (!source.origin()) {
            String unicodeOverride = "(#ce_line_marker = '" + ContainerTitleCodec.UNICODE_SHADOW_OVERRIDE_MARKER + "')";
            bind(bindings, "((#ce_line_marker = '" + ContainerTitleCodec.UNICODE_MARKER + "') or " + unicodeOverride + ")", "#ce_unicode");
            bind(bindings, "((#ce_line_marker = '" + ContainerTitleCodec.SHADOW_OVERRIDE_MARKER + "') or " + unicodeOverride + ")", "#ce_shadow_override");
            bind(bindings, "(#ce_unicode or (#ce_shadow_override or (#ce_line_marker = '" + ContainerTitleCodec.POSITION_MARKER + "')))", "#ce_positioned");
        }
        String x = source.coordinate(bindings, markerEnd, xEnd, "#ce_x");
        bind(bindings, "($ce_half_scale * (" + x + " - " + ContainerTitleCodec.X_BIAS + "))", "#ce_offset_x");
        String y = source.coordinate(bindings, xEnd, yEnd, "#ce_y");
        bind(bindings, "($ce_y_scale * " + y + ")", "#ce_offset_y");
        bind(bindings, "(('^' + #ce_line) - ('^' + " + prefix(yEnd) + "))", "#ce_ink_text");
        if (images) {
            if (!source.origin()) {
                bind(bindings, "(#ce_line_marker = '" + ContainerTitleCodec.IMAGE_MARKER + "')", "#ce_image");
            }
            int widthEnd = yEnd + GuiGlyphImage.DIMENSION_BYTES;
            int heightEnd = widthEnd + GuiGlyphImage.DIMENSION_BYTES;
            int ascentEnd = yEnd + GuiGlyphImage.TEXTURE_START;
            // 减去字段前缀时保留公共目录，避免纯数字贴图编号被 UI 转成数值。
            String texture = "(('" + GuiGlyphImage.DIRECTORY + "/^' + #ce_line) - ('^' + " + prefix(ascentEnd) + "))";
            imageFields(bindings, field(yEnd, widthEnd), field(widthEnd, heightEnd), field(heightEnd, ascentEnd), texture);
        }

        // 容器每层的 1px 原点同时保存数据。子控件只查找自己的祖先，避免跨工厂项取值。
        JsonObject origin = panel(1);
        JsonObject data = source.origin() ? origin : panel(0);
        data.addProperty("$ce_half_scale", scale * 0.5);
        data.addProperty("$ce_y_scale", -(double) scale);
        data.add("bindings", bindings);
        label.addProperty("anchor_from", "top_left");
        label.addProperty("anchor_to", topLeft ? "top_left" : "left_middle");
        label.addProperty("text_alignment", "left");
        JsonObject templates = faceTemplates(
                data,
                label,
                true,
                source,
                images,
                scale
        );
        JsonArray controls = new JsonArray(templates.size());
        for (Map.Entry<String, JsonElement> template : templates.entrySet()) {
            controls.add(GsonHelper.createObject(template.getKey(), template.getValue()));
        }
        if (plain != null) {
            // Title 和 Subtitle 可以在同一帧中混用原生文字和定位图层。原生标签从零宽工厂项的原点居中。
            plain.addProperty("anchor_from", "top_left");
            plain.addProperty("anchor_to", "center");
            plain.addProperty("text", "#text");
            JsonArray plainBindings = new JsonArray(2);
            plainBindings.add(fromSibling(LAYER_DATA, "#ce_line", "#text"));
            plainBindings.add(fromSibling(LAYER_DATA, images ? "(not (#ce_positioned or #ce_image))" : "(not #ce_positioned)", "#visible"));
            plain.add("bindings", plainBindings);
            controls.add(GsonHelper.createObject("plain_text", plain));
        }

        origin.addProperty("anchor_from", "top_left");
        origin.addProperty("anchor_to", "top_left");
        if (topLeft) {
            origin.add("offset", GsonHelper.createArray(ContainerTitleLayout.ORIGIN, 0));
        }
        origin.add("controls", controls);
        JsonArray children = new JsonArray(1);
        children.add(GsonHelper.createObject(ORIGIN, origin));
        JsonObject item = panel(0);
        item.add("controls", children);
        return item;
    }

    private static String prefix(int bytes) {
        return "('%." + bytes + "s' * #ce_line)";
    }

    static JsonObject faceTemplates(
            JsonObject data,
            JsonObject label,
            boolean verticalOffset,
            String sourceControl,
            boolean images,
            int scale
    ) {
        return faceTemplates(
                data,
                label,
                verticalOffset,
                new LayerSource(sourceControl, false),
                images,
                scale
        );
    }

    private static JsonObject faceTemplates(
            JsonObject data,
            JsonObject label,
            boolean verticalOffset,
            LayerSource source,
            boolean images,
            int scale
    ) {
        JsonObject controls = new JsonObject();
        JsonObject offsets = new JsonObject();
        offsets.addProperty("#ce_offset_x", 0.0);
        if (verticalOffset || images) {
            offsets.addProperty("#ce_offset_y", 0.0);
        }
        data.add("property_bag", offsets);
        if (!source.origin()) {
            controls.add(LAYER_DATA, data);
        }
        label.addProperty("text", "#text");
        label.addProperty("use_anchored_offset", true);
        JsonObject properties = new JsonObject();
        properties.addProperty("#anchored_offset_value_x", 1.0);
        properties.addProperty("#anchored_offset_value_y", verticalOffset ? 1.0 : 0.0);
        label.add("property_bag", properties);
        JsonArray bindings = new JsonArray(4);
        bindings.add(source.binding("#ce_offset_x", "#anchored_offset_value_x"));
        if (verticalOffset) {
            bindings.add(source.binding("#ce_offset_y", "#anchored_offset_value_y"));
        }
        bindings.add(source.binding("#ce_ink_text", "#text"));
        label.add("bindings", bindings);
        controls.add("text", source.textFace(label, false, false, ContainerTitleCodec.POSITION_MARKER));
        controls.add("unicode_text", source.textFace(label, true, false, ContainerTitleCodec.UNICODE_MARKER));
        controls.add("shadow_override_text", source.textFace(label, false, true, ContainerTitleCodec.SHADOW_OVERRIDE_MARKER));
        controls.add("unicode_shadow_override_text", source.textFace(label, true, true, ContainerTitleCodec.UNICODE_SHADOW_OVERRIDE_MARKER));
        if (images) {
            controls.add("glyph_image", image(data, label, source, scale));
        }
        return controls;
    }

    private static String field(int start, int end) {
        return "(('^' + " + prefix(end) + ") - ('^' + " + prefix(start) + "))";
    }

    static void imageFields(JsonArray bindings, String width, String height, String ascent, String texture) {
        bind(bindings, "(" + width + " + 0)", "#ce_image_w");
        bind(bindings, "(" + height + " + 0)", "#ce_image_h");
        bind(bindings, "(" + ascent + " + 0 - " + GuiGlyphImage.ASCENT_BIAS + ")", "#ce_ascent");
        bind(bindings, texture, "#ce_texture");
    }

    private static JsonObject image(JsonObject data, JsonObject label, LayerSource source, int scale) {
        JsonArray fields = data.getAsJsonArray("bindings");
        boolean centered = "left_middle".equals(label.get("anchor_to").getAsString());
        data.addProperty("$ce_scale", (double) scale);
        // 字体的 7px 基线随字号缩放，居中标签所在的 1px 原点偏移只应用一次。
        data.addProperty("$ce_image_origin_y", centered ? 1.0 : 0.0);
        bind(fields, "(#ce_offset_y + ($ce_scale * (7.0 - #ce_ascent)) + $ce_image_origin_y)", "#ce_image_y");
        JsonObject image = panel(1);
        image.addProperty("type", "image");
        image.addProperty("anchor_from", "top_left");
        image.addProperty("anchor_to", "top_left");
        image.addProperty("use_anchored_offset", true);
        if (label.has("layer")) {
            image.add("layer", label.get("layer"));
        }
        if (label.has("alpha")) {
            image.add("alpha", label.get("alpha"));
        }
        JsonObject properties = new JsonObject();
        for (String name : new String[]{"#anchored_offset_value_x", "#anchored_offset_value_y", "#size_binding_x", "#size_binding_y"}) {
            properties.addProperty(name, 0.0);
        }
        image.add("property_bag", properties);
        JsonArray bindings = new JsonArray();
        bindings.add(source.binding(source.origin() ? marker(ContainerTitleCodec.IMAGE_MARKER) : "#ce_image", "#visible"));
        JsonObject texture = source.binding("#ce_texture", "#texture");
        texture.addProperty("binding_condition", "visible");
        bindings.add(texture);
        bindings.add(source.binding("#ce_image_w", "#size_binding_x"));
        bindings.add(source.binding("#ce_image_h", "#size_binding_y"));
        bindings.add(source.binding("#ce_offset_x", "#anchored_offset_value_x"));
        bindings.add(source.binding("#ce_image_y", "#anchored_offset_value_y"));
        image.add("bindings", bindings);
        return image;
    }

    private static String marker(String value) {
        return "(#ce_line_marker = '" + value + "')";
    }

    private record LayerSource(String control, boolean origin) {
        private String coordinate(JsonArray bindings, int start, int end, String property) {
            String value = "(" + prefix(end) + " - " + prefix(start) + " + 0)";
            if (this.origin) {
                return value;
            }
            bind(bindings, value, property);
            return property;
        }

        private JsonObject binding(String property, String target) {
            return this.origin ? fromAncestor(this.control, property, target) : fromSibling(this.control, property, target);
        }

        private JsonObject textFace(JsonObject template, boolean unicode, boolean overrideShadow, String lineMarker) {
            JsonObject label = template.deepCopy();
            label.addProperty("font_type", unicode ? "unicode" : "default");
            label.addProperty("shadow", template.get("shadow").getAsBoolean() != overrideShadow);
            String visible;
            if (this.origin) {
                visible = marker(lineMarker);
            } else {
                String font = unicode ? "#ce_unicode" : "(not #ce_unicode)";
                String shadow = overrideShadow ? "#ce_shadow_override" : "(not #ce_shadow_override)";
                visible = "(#ce_positioned and (" + font + " and " + shadow + "))";
            }
            label.getAsJsonArray("bindings").add(this.binding(visible, "#visible"));
            return label;
        }
    }

    public static JsonObject fromSibling(String control, String source, String target) {
        JsonObject binding = fromControl(control, source, target);
        binding.addProperty("resolve_sibling_scope", true);
        return binding;
    }

    static JsonObject fromAncestor(String control, String source, String target) {
        JsonObject binding = fromControl(control, source, target);
        binding.addProperty("resolve_ancestor_scope", true);
        return binding;
    }

    private static JsonObject panel(int size) {
        JsonObject panel = new JsonObject();
        panel.addProperty("type", "panel");
        panel.add("size", GsonHelper.createArray(size, size));
        return panel;
    }

    static JsonArray collectionBindings(String collection) {
        JsonArray bindings = new JsonArray();
        JsonObject details = new JsonObject();
        details.addProperty("binding_type", "collection_details");
        details.addProperty("binding_collection_name", collection);
        details.addProperty("binding_collection_prefix", "ce");
        bindings.add(details);
        return bindings;
    }
}
