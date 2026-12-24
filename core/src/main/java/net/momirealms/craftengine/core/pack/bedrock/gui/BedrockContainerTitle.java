package net.momirealms.craftengine.core.pack.bedrock.gui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.bedrock.text.ContainerTitleCodec;
import net.momirealms.craftengine.bedrock.text.ContainerTitleLayout;

import static net.momirealms.craftengine.bedrock.text.ContainerTitleCodec.NATIVE_MENU_MARKER;
import static net.momirealms.craftengine.core.pack.bedrock.gui.BedrockMenuControls.WIDTH;
import static net.momirealms.craftengine.core.pack.bedrock.gui.BedrockMenuControls.position;
import static net.momirealms.craftengine.core.pack.bedrock.gui.BedrockTitleLayers.bind;
import static net.momirealms.craftengine.core.util.GsonHelper.createArray;
import static net.momirealms.craftengine.core.util.GsonHelper.createObject;

final class BedrockContainerTitle {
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
        String prefix = ContainerTitleCodec.chestMarker(rows) + ContainerTitleCodec.COUNT_PREFIX;
        return "($ce_valid_title and (not (($ce_preview - '" + prefix + "') = $ce_preview)))";
    }

    static String nativeCondition() {
        return "$ce_valid_title";
    }

    private static String chestPrefix(int rows) {
        return "§z§" + rows + RESET;
    }

    static void screenHeader(JsonObject screen, int firstRow) {
        // 同一屏幕只解析一次。预览长度最多容纳一个完整的行号标记和首项，不在正文中搜索标记。
        if (firstRow == 0) {
            screen.addProperty("$ce_head", nativeHeader("$ce_title"));
        } else {
            String prefix = chestPrefix(firstRow) + RESET + ContainerTitleCodec.chestMarker(firstRow);
            screen.addProperty("$ce_preview", take("$ce_title", ContainerTitleCodec.utf8Length(prefix, 0) + HEAD_BYTES));
            StringBuilder head = new StringBuilder("(('^' + $ce_preview)");
            for (int rows = firstRow; rows < firstRow + 3; rows++) {
                String marker = ContainerTitleCodec.chestMarker(rows);
                appendMarker(head, chestPrefix(rows) + marker);
                appendMarker(head, chestPrefix(rows) + RESET + marker);
                appendMarker(head, marker);
                appendMarker(head, RESET + marker);
            }
            screen.addProperty("$ce_head", take(head.append(')').toString(), HEAD_BYTES));
        }
        screen.addProperty("$ce_checked", checkedHeader("$ce_head"));
        screen.addProperty("$ce_valid_title", validNumbers("$ce_checked"));
    }

    private static void appendMarker(StringBuilder head, String marker) {
        head.append(" - '^").append(marker).append("'");
    }

    private static String nativeHeader(String source) {
        // 普通标题会保留 ^，完整标记只允许出现在开头。
        String preview = take(source, RESET_BYTES + NATIVE_HEADER_BYTES + ContainerTitleCodec.ENTRY_BYTES);
        return take("(('^' + " + preview + ") - '^" + RESET + NATIVE_MENU_MARKER + "' - '^" + NATIVE_MENU_MARKER + "')", HEAD_BYTES);
    }

    private static String take(String source, int bytes) {
        return "('%." + bytes + "s' * " + source + ")";
    }

    private static String field(String head, int start, int end) {
        return "(" + take(head, end) + " - " + take(head, start) + ")";
    }

    private static String checkedHeader(String head) {
        // 先核对分隔符位置和数字字符，只按检查结果取零字节或完整首项，不执行标题中的格式串。
        String first = ContainerTitleCodec.COUNT_SUFFIX + ContainerTitleCodec.FORMAT_PREFIX;
        String second = "s" + ContainerTitleCodec.FORMAT_PREFIX;
        String form = ContainerTitleCodec.COUNT_PREFIX + first + second + "s";
        String valid = "((" + take(head, 1) + " = '" + ContainerTitleCodec.COUNT_PREFIX + "')"
                + " and (" + field(head, COUNT_END, COUNT_END + first.length()) + " = '" + first + "')"
                + " and (" + field(head, OFFSET_END, OFFSET_END + second.length()) + " = '" + second + "')"
                + " and (" + field(head, HEAD_BYTES - 1, HEAD_BYTES) + " = 's')"
                + " and ((" + head + " - '0' - '1' - '2' - '3' - '4' - '5' - '6' - '7' - '8' - '9') = '" + form + "'))";
        return "(('%.' + (" + valid + " * " + HEAD_BYTES + ") + 's') * " + head + ")";
    }

    private static String validNumbers(String head) {
        // 纯位移标题允许第一层为空，但首项偏移必须正好越过整张索引表。
        String count = "(" + field(head, 1, COUNT_END) + " + 0)";
        String offset = "(" + field(head, OFFSET_END - NUMBER_BYTES, OFFSET_END) + " + 0)";
        String length = "(" + field(head, HEAD_BYTES - 1 - NUMBER_BYTES, HEAD_BYTES - 1) + " + 0)";
        return "((" + count + " > 0) and (" + count + " < " + (ContainerTitleCodec.MAX_LAYERS + 1) + ")"
                + " and (" + offset + " = (" + ContainerTitleCodec.ENTRY_BYTES + " * " + count + "))"
                + " and ((" + offset + " + " + length + ") < " + (ContainerTitleCodec.MAX_BYTES + 1) + "))";
    }

    static JsonObject chestLayers(int rows) {
        return containerLayers(ContainerTitleCodec.chestMarker(rows), "#ce_raw - '" + chestPrefix(rows) + "'");
    }

    static JsonObject nativeBackground() {
        JsonObject layers = containerLayers(NATIVE_MENU_MARKER, "#ce_raw");
        return createObject("controls", createArray(createObject("title_layers", layers)));
    }

    private static JsonObject containerLayers(String marker, String raw) {
        JsonArray bindings = new JsonArray(6);
        JsonObject trigger = new JsonObject();
        trigger.addProperty("binding_name", "#gamepad_helper_visible");
        bindings.add(trigger);
        bind(bindings, "($ce_text + ('%.0s' * #gamepad_helper_visible))", "#ce_raw");
        JsonObject panel = titleLayers(bindings, raw, marker);
        panel.addProperty("$ce_text", "$container_title");
        return panel;
    }

    private static JsonObject titleLayers(JsonArray bindings, String raw, String marker) {
        bind(bindings, "(" + raw + " - '" + RESET + marker + "' - '" + marker + "')", "#ce_data");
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
        bind(bindings, "('%." + ContainerTitleCodec.COUNT_BYTES + "s' * #ce_data)", "#ce_count");
        bind(bindings, "(#ce_count - '" + ContainerTitleCodec.COUNT_PREFIX + "' - '" + ContainerTitleCodec.COUNT_SUFFIX + "' + 0)", "#collection_length");
        bind(bindings, "(#ce_data - #ce_count)", "#ce_payload");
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
        return BedrockTitleLayers.positionedLayer(label, bindings, true, images);
    }

    static JsonObject tradeLabel() {
        // 交易界面的名称在打开后才绑定，经典和 Pocket 共用该标签。保留一行高度以免交易控件上移。
        JsonArray bindings = new JsonArray(5);
        bindings.add(BedrockTitleLayers.fromAncestor("villager_name_label", "#ce_wire", "#ce_raw"));
        JsonObject layers = titleLayers(bindings, "#ce_raw", NATIVE_MENU_MARKER);
        layers.addProperty("anchor_from", "top_middle");
        layers.add("offset", createArray(TITLE_X - WIDTH / 2, 1));
        layers.addProperty("layer", -1);
        JsonObject label = new JsonObject();
        label.addProperty("text", "#text");
        label.add("bindings", tradeNameBindings());
        label.add("controls", createArray(createObject("title_layers", layers)));
        return label;
    }

    private static JsonArray tradeNameBindings() {
        // 交易名称可能带重置码和等级后缀，先检查图层数和第一项格式，再截取编码部分。
        int maxTitleBytes = RESET_BYTES + NATIVE_HEADER_BYTES + ContainerTitleCodec.MAX_BYTES;
        JsonArray name = new JsonArray(6);
        JsonObject source = new JsonObject();
        source.addProperty("binding_name", "#name_label");
        source.addProperty("binding_condition", "always_when_visible");
        name.add(source);
        bind(name, nativeHeader("#name_label"), "#ce_head");
        bind(name, checkedHeader("#ce_head"), "#ce_checked");
        bind(name, validNumbers("#ce_checked"), "#ce_custom");
        bind(name, "(('%.' + (#ce_custom * " + maxTitleBytes + ") + 's') * #name_label)", "#ce_wire");
        bind(name, "((#name_label - #ce_wire) + (('%.' + (#ce_custom * 1) + 's') * ' '))", "#text");
        return name;
    }
}
