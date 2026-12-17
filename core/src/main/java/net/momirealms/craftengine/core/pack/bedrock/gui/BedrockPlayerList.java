package net.momirealms.craftengine.core.pack.bedrock.gui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.bedrock.text.ContainerTitleLayout;
import net.momirealms.craftengine.bedrock.text.GuiGlyphImage;
import net.momirealms.craftengine.bedrock.text.PlayerListFrame;
import net.momirealms.craftengine.bedrock.text.PlayerListOverlays;
import net.momirealms.craftengine.core.pack.bedrock.JavaResourcePack;
import net.momirealms.craftengine.core.util.ClientPngReader;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.ImageUtils;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static net.momirealms.craftengine.core.pack.bedrock.gui.BedrockTitleLayers.bind;
import static net.momirealms.craftengine.core.pack.bedrock.gui.BedrockTitleLayers.fromControl;
import static net.momirealms.craftengine.core.util.GsonHelper.createObject;

public final class BedrockPlayerList {
    private static final String SOURCE = "ce_tab_data";
    private static final String IMAGES = "ce_tab_images";
    private static final String LAYERS = "ce_tab_layers";
    private static final int IMAGE_COUNT = PlayerListFrame.HEADER_START;
    private static final int LAYER_COUNT = IMAGE_COUNT + PlayerListOverlays.COUNT_BYTES;
    private static final int LAYER_BYTES = LAYER_COUNT + PlayerListOverlays.COUNT_BYTES;
    private static final int IMAGE_START = IMAGE_COUNT + PlayerListOverlays.HEADER_BYTES;

    private BedrockPlayerList() {
    }

    static void write(JavaResourcePack resources, Path pack, JsonObject hud, boolean images) throws IOException {
        JsonObject templates = GsonHelper.readJsonFromResource("/bedrock/player_list/hud.json").getAsJsonObject();
        for (Map.Entry<String, JsonElement> template : templates.entrySet()) {
            hud.add(template.getKey(), template.getValue());
        }
        JsonArray data = hud.getAsJsonObject(SOURCE).getAsJsonArray("bindings");
        String marker = "('%." + PlayerListFrame.PREFIX.length() + "s' * #ce_wire)";
        bind(data, "(" + marker + " = '" + PlayerListFrame.PREFIX + "')", "#ce_active");
        JsonArray bindings = hud.getAsJsonObject("ce_tab_board").getAsJsonArray("bindings");
        bindPositions(data);
        bind(data, number(LAYER_BYTES, IMAGE_START), "#ce_layer_bytes");
        bind(data, "(#ce_content_start + #ce_layer_bytes)", "#ce_body_start");
        bind(data, "(('^' + #ce_wire) - ('^' + (('%.' + #ce_body_start + 's') * #ce_wire)))", "#ce_body");
        if (images) {
            writeImages(hud);
        }
        writeLayers(hud, images);
        bind(data, "#ce_body", "#text");
        bindings.add(fromControl(SOURCE, "#ce_body", "#text"));
        bind(bindings, "(not (#text = ''))", "#visible");
        writeRowBackgrounds(hud, data, pack);
        writePingGlyphs(resources, pack);
        JsonArray insert = new JsonArray();
        for (String control : new String[]{SOURCE, "ce_tab_keyboard"}) {
            insert.add(createObject(control + "@hud." + control, new JsonObject()));
        }
        JsonObject append = new JsonObject();
        append.addProperty("array_name", "controls");
        append.addProperty("operation", "insert_back");
        append.add("value", insert);
        hud.getAsJsonObject("root_panel").getAsJsonArray("modifications").add(append);
        GsonHelper.writeJsonFile(GsonHelper.readJsonFromResource("/bedrock/player_list/pause.json"), pack.resolve("ui/pause_screen.json"));
    }

    private static JsonObject visibleTitle(String target) {
        JsonObject binding = new JsonObject();
        binding.addProperty("binding_name", "#player_list_title");
        binding.addProperty("binding_name_override", target);
        binding.addProperty("binding_condition", "always_when_visible");
        return binding;
    }

    private static String number(int start, int end) {
        return "(('^' + ('%." + end + "s' * #ce_wire)) - ('^' + ('%." + start + "s' * #ce_wire)) + 0)";
    }

    private static void bindPositions(JsonArray bindings) {
        // 强制在单独的绑定中把定长字符串转为数值，避免乘法被当作字符串格式化。
        bind(bindings, number(IMAGE_COUNT, LAYER_COUNT), "#ce_image_count");
        bind(bindings, number(LAYER_COUNT, LAYER_BYTES), "#ce_layer_count");
        bind(bindings, "(" + IMAGE_START + " + (#ce_image_count * " + PlayerListOverlays.ENTRY_BYTES + "))", "#ce_index_start");
        bind(bindings, "(#ce_index_start + (#ce_layer_count * " + PlayerListOverlays.LAYER_ENTRY_BYTES + "))", "#ce_content_start");
    }

    private static JsonObject factory(JsonObject hud, String collection, String template, int countStart) {
        JsonObject stack = topLeft("stack_panel", 0);
        stack.addProperty("orientation", "horizontal");
        stack.addProperty("collection_name", collection);
        stack.addProperty("layer", 1);
        JsonObject factory = new JsonObject();
        factory.addProperty("name", collection + "_factory");
        factory.addProperty("control_name", template);
        factory.addProperty("max_children_size", PlayerListOverlays.MAX_ELEMENTS);
        stack.add("factory", factory);
        // 首次按下 TAB 时直接读取当前报文，避免隐藏期间的数据更新导致工厂漏建控件。
        JsonArray counts = new JsonArray(2);
        counts.add(visibleTitle("#ce_wire"));
        bind(counts, number(countStart, countStart + PlayerListOverlays.COUNT_BYTES), "#collection_length");
        stack.add("bindings", counts);
        hud.getAsJsonObject("ce_tab_board").getAsJsonArray("controls").add(createObject(collection, stack));
        return stack;
    }

    private static String slice(String start, String end, String prefix) {
        String before = "(('%.' + " + start + " + 's') * #ce_wire)";
        String after = "(('%.' + " + end + " + 's') * #ce_wire)";
        return "(('" + prefix + "^' + " + after + ") - ('^' + " + before + "))";
    }

    private static void writeLayers(JsonObject hud, boolean images) {
        JsonObject stack = factory(hud, LAYERS, "hud.ce_tab_layer", LAYER_COUNT);
        stack.add("offset", GsonHelper.createArray(-ContainerTitleLayout.ORIGIN, 0));
        JsonArray bindings = BedrockTitleLayers.collectionBindings(LAYERS);
        bindings.add(visibleTitle("#ce_wire"));
        bindPositions(bindings);
        int stride = PlayerListOverlays.LAYER_ENTRY_BYTES;
        bind(bindings, "(#ce_index_start + (#ce_collection_index * " + stride + "))", "#ce_pos");
        bind(bindings, slice("#ce_pos", "(#ce_pos + " + stride + ")", "!"), "#ce_slot");
        int middle = PlayerListOverlays.OFFSET_BYTES;
        bind(bindings, "(" + field(0, middle, "") + " + 0)", "#ce_relative_begin");
        bind(bindings, "(" + field(middle, stride, "") + " + 0)", "#ce_relative_end");
        bind(bindings, "(#ce_content_start + #ce_relative_begin)", "#ce_begin");
        bind(bindings, "(#ce_content_start + #ce_relative_end)", "#ce_end");
        bind(bindings, slice("#ce_begin", "#ce_end", ""), "#ce_line");
        JsonObject label = new JsonObject();
        label.addProperty("type", "label");
        label.addProperty("localize", false);
        label.addProperty("shadow", true);
        JsonArray size = new JsonArray(2);
        size.add("default");
        size.add(10);
        label.add("size", size);
        hud.add("ce_tab_layer", BedrockTitleLayers.positionedLayer(label, bindings, true, images));
    }

    private static void writeImages(JsonObject hud) {
        factory(hud, IMAGES, "hud.ce_tab_image", IMAGE_COUNT);
        int stride = PlayerListOverlays.ENTRY_BYTES;
        JsonArray bindings = BedrockTitleLayers.collectionBindings(IMAGES);
        bindings.add(visibleTitle("#ce_wire"));
        bind(bindings, "((" + stride + " * #ce_collection_index) + " + IMAGE_START + ")", "#ce_pos");
        bind(bindings, slice("#ce_pos", "(#ce_pos + " + stride + ")", "!"), "#ce_slot");
        int x = PlayerListOverlays.POSITION_BYTES;
        int y = x + PlayerListOverlays.POSITION_BYTES;
        int width = y + GuiGlyphImage.DIMENSION_BYTES;
        int height = width + GuiGlyphImage.DIMENSION_BYTES;
        bind(bindings, "(" + field(0, x, "") + " + 0)", "#ce_x");
        bind(bindings, "($ce_half_scale * (#ce_x - " + PlayerListOverlays.POSITION_BIAS + "))", "#anchored_offset_value_x");
        bind(bindings, "(" + field(x, y, "") + " + 0 - " + PlayerListOverlays.POSITION_BIAS + ")", "#anchored_offset_value_y");
        bind(bindings, "(" + field(y, width, "") + " + 0)", "#size_binding_x");
        bind(bindings, "(" + field(width, height, "") + " + 0)", "#size_binding_y");
        bind(bindings, "(" + field(height, stride, GuiGlyphImage.DIRECTORY + "/") + " - '|')", "#texture").addProperty("binding_condition", "visible");
        JsonObject image = topLeft("image", 1);
        image.addProperty("$ce_half_scale", 0.5);
        image.addProperty("use_anchored_offset", true);
        image.addProperty("keep_ratio", false);
        JsonObject properties = new JsonObject();
        for (String property : new String[]{"#anchored_offset_value_x", "#anchored_offset_value_y", "#size_binding_x", "#size_binding_y"}) {
            properties.addProperty(property, 0.0);
        }
        image.add("property_bag", properties);
        image.add("bindings", bindings);
        JsonObject origin = topLeft("panel", 1);
        JsonArray images = new JsonArray(1);
        images.add(createObject("image", image));
        origin.add("controls", images);
        JsonObject entry = topLeft("panel", 0);
        JsonArray origins = new JsonArray(1);
        origins.add(createObject("origin", origin));
        entry.add("controls", origins);
        hud.add("ce_tab_image", entry);
    }

    private static String field(int start, int end, String prefix) {
        return "(('" + prefix + "^' + ('%." + (end + 1) + "s' * #ce_slot)) - ('^' + ('%." + (start + 1) + "s' * #ce_slot)))";
    }

    private static JsonObject topLeft(String type, int size) {
        JsonObject control = new JsonObject();
        control.addProperty("type", type);
        control.addProperty("anchor_from", "top_left");
        control.addProperty("anchor_to", "top_left");
        control.add("size", GsonHelper.createArray(size, size));
        return control;
    }

    private static void writeRowBackgrounds(JsonObject hud, JsonArray data, Path pack) throws IOException {
        JsonArray columns = hud.getAsJsonObject("ce_tab_columns").getAsJsonArray("controls");
        for (int i = 0; i < PlayerListFrame.RULER_COUNT; i++) {
            JsonObject ruler = new JsonObject();
            JsonArray bindings = new JsonArray();
            String field = "#ce_ruler_" + i;
            int start = PlayerListFrame.PREFIX.length() + i * PlayerListFrame.RULER_BYTES;
            String before = "('%." + start + "s' * #ce_wire)";
            String after = "('%." + (start + PlayerListFrame.RULER_BYTES) + "s' * #ce_wire)";
            bind(data, "((('^' + " + after + ") - ('^' + " + before + ")) - '|')", field);
            bindings.add(fromControl(SOURCE, field, "#text"));
            ruler.add("bindings", bindings);
            if (i == 0) {
                ruler.addProperty("visible", false);
                bind(bindings, "(not (#text = ''))", "#visible");
                hud.add("ce_tab_top@hud.ce_tab_ruler", ruler);
            } else {
                columns.add(createObject("ruler_" + i + (i == 1 ? "@hud.ce_tab_ruler" : "@hud.ce_tab_column"), ruler));
            }
        }
        BufferedImage pattern = new BufferedImage(64, PlayerListFrame.ROW_HEIGHT, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < pattern.getHeight() - 1; y++) {
            for (int x = 0; x < pattern.getWidth(); x++) {
                pattern.setRGB(x, y, 0x20ffffff);
            }
        }
        ImageUtils.writePng(pattern, pack.resolve("textures/ce/ui/tab_rows.png"));
    }

    private static void writePingGlyphs(JavaResourcePack resources, Path pack) throws IOException {
        Path file = pack.resolve("font/glyph_E2.png");
        BufferedImage spacers;
        try (InputStream input = Files.newInputStream(file)) {
            spacers = ClientPngReader.read(input);
        }
        BufferedImage page = new BufferedImage(spacers.getWidth(), spacers.getHeight(), BufferedImage.TYPE_INT_ARGB);
        int cell = page.getWidth() / 16;
        Graphics2D graphics = page.createGraphics();
        try {
            graphics.drawImage(spacers, 0, 0, null);
            for (int level = 0; level < PlayerListFrame.PING_LEVELS; level++) {
                BufferedImage icon = pingIcon(resources, level);
                for (int inset = 0; inset < 2; inset++) {
                    int slot = (PlayerListFrame.PING_FIRST + inset * PlayerListFrame.PING_LEVELS + level) & 255;
                    int left = slot % 16 * cell + (cell - 10 - inset) / 2;
                    int top = slot / 16 * cell + cell / 2 - 4;
                    graphics.drawImage(icon, left + inset, top, 10, 8, null);
                    if (inset == 1) {
                        page.setRGB(left, top, 0x01000000);
                    }
                }
            }
        } finally {
            graphics.dispose();
        }
        ImageUtils.writePng(page, file);
    }

    private static BufferedImage pingIcon(JavaResourcePack resources, int level) throws IOException {
        String sprite = level == 0 ? "unknown" : Integer.toString(level);
        try (InputStream input = resources.openResource("assets/minecraft/textures/gui/sprites/icon/ping_" + sprite + ".png")) {
            if (input != null) {
                return ClientPngReader.read(input);
            }
        }
        // Java 1.20 and 1.20.1 still use the shared GUI atlas.
        try (InputStream input = resources.openResource("assets/minecraft/textures/gui/icons.png")) {
            if (input != null) {
                BufferedImage atlas = ClientPngReader.read(input);
                int scale = atlas.getWidth() / 256;
                if (scale > 0 && atlas.getHeight() >= 224 * scale) {
                    return atlas.getSubimage(0, (176 + (5 - level) * 8) * scale, 10 * scale, 8 * scale);
                }
            }
        }
        BufferedImage icon = new BufferedImage(10, 8, BufferedImage.TYPE_INT_ARGB);
        for (int bar = 0; bar < 5; bar++) {
            for (int y = 6 - bar; y < 8; y++) {
                icon.setRGB(2 * bar, y, bar < level ? 0xff88ee55 : 0xff555555);
            }
        }
        return icon;
    }
}
