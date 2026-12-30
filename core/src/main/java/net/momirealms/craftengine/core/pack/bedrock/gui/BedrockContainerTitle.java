package net.momirealms.craftengine.core.pack.bedrock.gui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.bedrock.text.ContainerTitleCodec;
import net.momirealms.craftengine.bedrock.text.ContainerTitleLayout;

import java.util.function.BiConsumer;

import static net.momirealms.craftengine.bedrock.text.ContainerTitleCodec.NATIVE_MENU_MARKER;
import static net.momirealms.craftengine.core.pack.bedrock.gui.BedrockMenuControls.position;
import static net.momirealms.craftengine.core.pack.bedrock.gui.BedrockTitleLayers.bind;
import static net.momirealms.craftengine.core.util.GsonHelper.createArray;
import static net.momirealms.craftengine.core.util.GsonHelper.createObject;

final class BedrockContainerTitle {
    static final String VALID_TITLE = "$ce_5_valid_title";
    private static final String COLLECTION = "ce_title_layers";
    private static final String RESET = "§r";
    private static final int RESET_BYTES = ContainerTitleCodec.utf8Length(RESET, 0);
    private static final int COUNT_END = ContainerTitleCodec.COUNT_BYTES - 1;
    private static final int OFFSET_END = COUNT_END + ContainerTitleCodec.FORMAT_BYTES;
    private static final int HEAD_BYTES = ContainerTitleCodec.COUNT_BYTES + ContainerTitleCodec.ENTRY_BYTES;
    private static final int NUMBER_BYTES = ContainerTitleCodec.COUNT_BYTES - 2;
    private static final int NATIVE_HEADER_BYTES = ContainerTitleCodec.utf8Length(NATIVE_MENU_MARKER, 0) + ContainerTitleCodec.COUNT_BYTES;
    private static final int TITLE_X = 8 - ContainerTitleLayout.ORIGIN;

    private BedrockContainerTitle() {
    }

    static String chestCondition(int rows) {
        return "$ce_6_row_" + rows;
    }

    static String screenCondition(boolean pocketClassicMenus) {
        return pocketClassicMenus ? VALID_TITLE : "($desktop_screen and " + VALID_TITLE + ")";
    }

    private static String chestPrefix(int rows) {
        return "§z§" + rows + RESET;
    }

    static String geyserRowCondition(int rows) {
        String prefix = chestPrefix(rows);
        return "(" + take("$ce_0_title", ContainerTitleCodec.utf8Length(prefix, 0)) + " = '" + prefix + "')";
    }

    static JsonObject screenHeader(JsonObject screen, int firstRow) {
        // 普通标题只检查定长前缀。标记可能出现在正文，匹配后仍要按顺序校验完整头部。
        String prefix = firstRow == 0 ? RESET + NATIVE_MENU_MARKER : chestPrefix(firstRow) + RESET + ContainerTitleCodec.chestMarker(firstRow);
        screen.addProperty("$ce_0_title", "$container_title");
        screen.addProperty("$ce_1_preview", take("$ce_0_title", ContainerTitleCodec.utf8Length(prefix, 0) + HEAD_BYTES));
        JsonObject header = new JsonObject();
        header.addProperty("requires", "(not (($ce_1_preview - '" + ContainerTitleCodec.MENU_MARKER + "') = $ce_1_preview))");
        // 同一组内基岩版按变量名排序求值，后续步骤只能引用编号更小的变量。
        screen.addProperty(VALID_TITLE + "|default", false);
        if (firstRow == 0) {
            header.addProperty("$ce_2_head", nativeHeader("$ce_1_preview"));
        } else {
            StringBuilder head = new StringBuilder("(('^' + $ce_1_preview)");
            for (int rows = firstRow; rows < firstRow + 3; rows++) {
                String marker = ContainerTitleCodec.chestMarker(rows);
                appendMarker(head, chestPrefix(rows) + marker);
                appendMarker(head, chestPrefix(rows) + RESET + marker);
                appendMarker(head, marker);
                appendMarker(head, RESET + marker);
            }
            header.addProperty("$ce_2_head", take(head.append(')').toString(), HEAD_BYTES));
        }
        validateHeader("$ce_", header::addProperty);
        if (firstRow != 0) {
            for (int rows = firstRow; rows < firstRow + 3; rows++) {
                String marker = ContainerTitleCodec.chestMarker(rows) + ContainerTitleCodec.COUNT_PREFIX;
                screen.addProperty(chestCondition(rows) + "|default", false);
                header.addProperty(chestCondition(rows), "(" + VALID_TITLE + " and (not (($ce_1_preview - '" + marker + "') = $ce_1_preview)))");
            }
        }
        return header;
    }

    private static void appendMarker(StringBuilder head, String marker) {
        head.append(" - '^").append(marker).append("'");
    }

    private static String nativeHeader(String preview) {
        // 普通标题会保留 ^，完整标记只允许出现在开头。
        return take("(('^' + " + preview + ") - '^" + RESET + NATIVE_MENU_MARKER + "' - '^" + NATIVE_MENU_MARKER + "')", HEAD_BYTES);
    }

    private static String take(String source, int bytes) {
        return "('%." + bytes + "s' * " + source + ")";
    }

    private static String field(String head, int start, int end) {
        return "(" + take(head, end) + " - " + take(head, start) + ")";
    }

    private static void validateHeader(String prefix, BiConsumer<String, String> assign) {
        // 屏幕变量和交易名称绑定共用校验步骤。分开计算格式和数值，避免客户端误判嵌套的长表达式。
        String head = prefix + "2_head";
        String first = ContainerTitleCodec.COUNT_SUFFIX + ContainerTitleCodec.FORMAT_PREFIX;
        String second = "s" + ContainerTitleCodec.FORMAT_PREFIX;
        String form = ContainerTitleCodec.COUNT_PREFIX + first + second + "s";
        assign.accept(prefix + "3_prefix", "((" + take(head, 1) + " = '" + ContainerTitleCodec.COUNT_PREFIX + "')"
                + " and (" + field(head, COUNT_END, COUNT_END + first.length()) + " = '" + first + "'))");
        assign.accept(prefix + "3_suffix", "((" + field(head, OFFSET_END, OFFSET_END + second.length()) + " = '" + second + "')"
                + " and (" + field(head, HEAD_BYTES - 1, HEAD_BYTES) + " = 's'))");
        assign.accept(prefix + "3_digits", "((" + head + " - '0' - '1' - '2' - '3' - '4' - '5' - '6' - '7' - '8' - '9') = '" + form + "')");
        assign.accept(prefix + "4_shape", "(" + prefix + "3_prefix and " + prefix + "3_suffix and " + prefix + "3_digits)");
        // 纯位移标题允许第一层为空，但首项偏移必须正好越过整张索引表。
        String count = prefix + "3_count";
        String offset = prefix + "3_offset";
        String length = prefix + "3_length";
        assign.accept(count, "(" + field(head, 1, COUNT_END) + " + 0)");
        assign.accept(offset, "(" + field(head, OFFSET_END - NUMBER_BYTES, OFFSET_END) + " + 0)");
        assign.accept(length, "(" + field(head, HEAD_BYTES - 1 - NUMBER_BYTES, HEAD_BYTES - 1) + " + 0)");
        assign.accept(prefix + "4_range", "((" + count + " > 0) and (" + count + " < " + (ContainerTitleCodec.MAX_LAYERS + 1) + "))");
        assign.accept(prefix + "4_index", "((" + offset + " = (" + ContainerTitleCodec.ENTRY_BYTES + " * " + count + "))"
                + " and ((" + offset + " + " + length + ") < " + (ContainerTitleCodec.MAX_BYTES + 1) + "))");
        assign.accept(prefix + "5_valid_title", "(" + prefix + "4_shape and " + prefix + "4_range and " + prefix + "4_index)");
    }

    static JsonObject chestLayers(int rows) {
        return containerLayers(ContainerTitleCodec.chestMarker(rows), "#ce_raw - '" + chestPrefix(rows) + "'");
    }

    static JsonObject nativeBackground() {
        JsonObject layers = containerLayers(NATIVE_MENU_MARKER, "#ce_raw");
        return createObject("controls", createArray(createObject("title_layers", layers)));
    }

    static JsonObject brewingTitle() {
        JsonObject layers = containerLayers(NATIVE_MENU_MARKER, "#ce_raw");
        layers.addProperty("ignored", "(not $ce_layout)");
        layers.add("offset", createArray(TITLE_X, -3));
        layers.addProperty("layer", 2);
        JsonObject insert = new JsonObject();
        insert.addProperty("array_name", "controls");
        insert.addProperty("operation", "insert_back");
        insert.add("value", createArray(createObject("title_layers", layers)));
        return createObject("modifications", createArray(insert));
    }

    private static JsonObject containerLayers(String marker, String raw) {
        JsonArray bindings = new JsonArray(6);
        JsonObject trigger = new JsonObject();
        trigger.addProperty("binding_name", "#gamepad_helper_visible");
        bindings.add(trigger);
        bind(bindings, "($ce_text + ('%.0s' * #gamepad_helper_visible))", "#ce_raw");
        bind(bindings, "(" + raw + " - '" + RESET + marker + "' - '" + marker + "')", "#ce_data");
        bind(bindings, take("#ce_data", ContainerTitleCodec.COUNT_BYTES), "#ce_count");
        bind(bindings, "(#ce_count - '" + ContainerTitleCodec.COUNT_PREFIX + "' - '" + ContainerTitleCodec.COUNT_SUFFIX + "' + 0)", "#collection_length");
        bind(bindings, "(#ce_data - #ce_count)", "#ce_payload");
        JsonObject panel = titleLayers(bindings);
        panel.addProperty("$ce_text", "$container_title");
        return panel;
    }

    private static JsonObject titleLayers(JsonArray bindings) {
        JsonObject panel = position(TITLE_X, 6, 0, 0);
        panel.addProperty("type", "stack_panel");
        panel.addProperty("orientation", "horizontal");
        panel.addProperty("layer", 1);
        panel.addProperty("collection_name", COLLECTION);
        JsonObject factory = new JsonObject();
        factory.addProperty("name", COLLECTION + "_factory");
        factory.addProperty("control_name", "ce_gui.title_layer");
        factory.addProperty("max_children_size", ContainerTitleCodec.MAX_LAYERS);
        panel.add("factory", factory);
        panel.add("bindings", bindings);
        return panel;
    }

    static JsonObject layerTemplate(boolean images) {
        JsonObject label = position(0, 0, 0, 0);
        label.add("size", createArray("default", "default"));
        label.addProperty("type", "label");
        label.addProperty("layer", 0);
        label.addProperty("localize", false);
        label.addProperty("text_alignment", "left");
        label.addProperty("shadow", false);
        JsonArray bindings = BedrockTitleLayers.layerBindings(COLLECTION, "title_layers");
        return BedrockTitleLayers.containerLayer(label, bindings, images);
    }

    static JsonObject tradeLabel() {
        // 名称在开窗后才绑定。经典和 Pocket 共用这行，隐藏文字时仍保留原来的高度。
        JsonObject layers = titleLayers(tradeNameBindings());
        JsonObject defaults = new JsonObject();
        defaults.addProperty("#ce_5_valid_title", false);
        layers.add("property_bag", defaults);
        layers.add("offset", createArray(TITLE_X, 1));
        JsonObject label = new JsonObject();
        label.addProperty("type", "label");
        label.addProperty("anchor_from", "top_middle");
        label.addProperty("anchor_to", "top_middle");
        label.addProperty("text", "#name_label");
        label.addProperty("color", "$title_text_color");
        label.addProperty("enable_profanity_filter", true);
        JsonArray bindings = new JsonArray(2);
        bindings.add(BedrockTitleLayers.fromSibling("title_layers", "#name_label", "#name_label"));
        bindings.add(BedrockTitleLayers.fromSibling("title_layers", "(not #ce_custom)", "#visible"));
        label.add("bindings", bindings);
        JsonObject row = new JsonObject();
        row.addProperty("text", " ");
        JsonArray size = createArray("100%");
        size.add(10);
        row.add("size", size);
        row.add("bindings", new JsonArray());
        JsonArray controls = new JsonArray(2);
        controls.add(createObject("title_layers", layers));
        controls.add(createObject("native_name", label));
        row.add("controls", controls);
        return row;
    }

    private static JsonArray tradeNameBindings() {
        // 交易名称可能带重置码和等级后缀，先检查图层数和第一项格式，再截取编码部分。
        int maxTitleBytes = RESET_BYTES + NATIVE_HEADER_BYTES + ContainerTitleCodec.MAX_BYTES;
        JsonArray name = new JsonArray(17);
        JsonObject source = new JsonObject();
        source.addProperty("binding_name", "#name_label");
        name.add(source);
        bind(name, nativeHeader(take("#name_label", RESET_BYTES + NATIVE_HEADER_BYTES + ContainerTitleCodec.ENTRY_BYTES)), "#ce_2_head");
        bind(name, "(" + take("#ce_2_head", 1) + " = '" + ContainerTitleCodec.COUNT_PREFIX + "')", "#ce_candidate");
        bind(name, "#ce_candidate", "#visible");
        validateHeader("#ce_", (key, expression) -> bind(name, expression, key).addProperty("binding_condition", "visible"));
        // 名称切回普通文本时仍要清空工厂，不能使用上一次可见时留下的校验结果。
        bind(name, "(#ce_candidate and #ce_5_valid_title)", "#ce_custom");
        String raw = "(('%.' + (#ce_custom * " + maxTitleBytes + ") + 's') * #name_label)";
        String count = take("#ce_2_head", ContainerTitleCodec.COUNT_BYTES);
        bind(name, "(" + raw + " - '" + RESET + NATIVE_MENU_MARKER + "' - '" + NATIVE_MENU_MARKER + "' - " + count + ")", "#ce_payload")
                .addProperty("binding_condition", "visible");
        // 非法名称的计数字段可能是文本，校验不通过时只将空串转为 0。
        bind(name, "((('%.' + (#ce_custom * " + COUNT_END + ") + 's') * #ce_2_head) - '" + ContainerTitleCodec.COUNT_PREFIX + "' + 0)", "#collection_length");
        return name;
    }
}
