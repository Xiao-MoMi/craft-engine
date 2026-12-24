package net.momirealms.craftengine.core.pack.bedrock.gui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.bedrock.text.BedrockTooltip;
import net.momirealms.craftengine.bedrock.text.ContainerTitleCodec;
import net.momirealms.craftengine.bedrock.text.ContainerTitleLayout;
import net.momirealms.craftengine.bedrock.text.InlineIcon;
import net.momirealms.craftengine.core.util.GsonHelper;
import org.jetbrains.annotations.Nullable;

import static net.momirealms.craftengine.core.pack.bedrock.gui.BedrockTitleLayers.*;
import static net.momirealms.craftengine.core.util.GsonHelper.createObject;

final class BedrockTooltipUi {
    private static final String ICONS = "ce_tooltip_icons";
    private static final int ICON_START = 1 + BedrockTooltip.STYLE_DIGITS + InlineIcon.COUNT_DIGITS;
    private static final int HEADER_BYTES = 3 * BedrockTooltip.STYLE_DIGITS;
    private static final int NAME_END_BYTES = ContainerTitleCodec.utf8Length(BedrockTooltip.NAME_END, 0);
    private static final String HEADER = "('%." + HEADER_BYTES + "s' * " + stripFormats(72) + ")";
    private static final String CODE = "(('^' + #ce_header) - '^" + BedrockTooltip.MARKER + "')";
    private static final String RECIPE_SCREEN = "(($screen_content = 'crafting.recipe_inventory_screen_content') or ($screen_content = 'furnace.furnace_panel'))";
    private static final int CURSOR_GAP = 10;
    private static final int GRID_STEP = 18;
    private static final int VERTICAL_RESERVE = 2 * CURSOR_GAP + 2;
    private static final int FIRST_COLUMN_SPACE = 220 + 4 * GRID_STEP;
    private static final int FALLBACK_WIDTH = 130;

    private BedrockTooltipUi() {
    }

    static JsonObject create(BedrockTooltipTextures textures, boolean layers) {
        JsonObject common = new JsonObject();
        common.addProperty("namespace", "common");
        if (layers) {
            common.add("ce_tooltip_icon", BedrockInlineIcons.template(ICONS, ICON_START, true));
        }
        JsonObject highlight = new JsonObject();
        highlight.addProperty("type", "panel");
        JsonArray children = new JsonArray();
        JsonObject slot = bundleVisibility();
        slot.addProperty("$hover_text_binding_name|default", "#hover_text");
        addControls(slot, false, textures, layers);
        children.add(createObject("highlight@common.highlight_slot", slot));
        children.add(createObject("white_border@common.white_border_slot", bundleVisibility()));
        highlight.add("controls", children);
        common.add("highlight_slot_panel", highlight);

        // 触屏保留原版选中面板的工厂、位置及淡出动画，只替换其中的物品详情。
        JsonObject replace = new JsonObject();
        replace.addProperty("array_name", "controls");
        replace.addProperty("operation", "replace");
        replace.addProperty("control_name", "item_panel_image");
        JsonObject details = new JsonObject();
        details.addProperty("type", "panel");
        details.add("size", size("100%c"));
        addControls(details, true, textures, layers);
        replace.add("value", createObject("ce_tooltip", details));
        JsonArray modifications = new JsonArray(1);
        modifications.add(replace);
        common.add("selected_item_details", createObject("modifications", modifications));
        return common;
    }

    private static String stripFormats(int bytes) {
        // 客户端可能在物品名前插入颜色和斜体。只清理用于识别的前缀，原文交给标签显示。
        StringBuilder prefix = new StringBuilder("(('%.").append(bytes).append("s' * #ce_raw)");
        for (char code = 'a'; code <= 'z'; code++) {
            prefix.append(" - '§").append(code).append("'");
        }
        return prefix.append(')').toString();
    }

    private static JsonArray header(boolean touch) {
        JsonArray bindings = new JsonArray();
        bindings.add(source(touch, "#ce_raw"));
        bind(bindings, HEADER, "#ce_header");
        return bindings;
    }

    private static JsonArray whenVisible(JsonArray bindings) {
        for (int i = 0; i < bindings.size(); i++) {
            bindings.get(i).getAsJsonObject().addProperty("binding_condition", "always_when_visible");
        }
        return bindings;
    }

    private static void addControls(JsonObject panel, boolean touch, BedrockTooltipTextures textures, boolean layers) {
        boolean styled = textures.styleCount() > 0;
        boolean fallback = textures.fallbackId() != null;
        JsonArray controls = new JsonArray(2);
        JsonArray backgrounds = touch ? controls : new JsonArray(2);
        String owner = fallback ? (touch ? "ce_tooltip" : "ce_cursor") : null;
        if (!fallback) {
            controls.add(createObject("vanilla", vanilla(touch, textures.styleCount())));
        }
        if (styled) {
            backgrounds.add(createObject("background", background(touch, layers, null, owner)));
        }
        if (fallback) {
            backgrounds.add(createObject("default_background", background(touch, layers, textures.fallbackId(), styled ? owner : null)));
        }
        if (touch) {
            if (fallback) {
                panel.addProperty("visible", false);
                panel.add("bindings", tooltipBindings(true, textures.styleCount()));
            }
        } else {
            controls.add(createObject("ce_cursor", cursor(backgrounds, textures)));
        }
        panel.add("controls", controls);
    }

    private static JsonArray tooltipBindings(boolean touch, int styles) {
        // 覆盖默认样式时只需判断原文是否为空。可见时在当前槽位解析一次，供背景、边框和名称共用。
        JsonArray bindings = new JsonArray(6);
        bindings.add(source(touch, "#ce_raw"));
        bind(bindings, "(not (#ce_raw = ''))", "#visible");
        if (styles > 0) {
            JsonArray style = new JsonArray(4);
            bind(style, HEADER, "#ce_header");
            bindStyle(style, styles);
            bindings.addAll(whenVisible(style));
        }
        return bindings;
    }

    private static void bindStyle(JsonArray bindings, int styles) {
        bind(bindings, CODE, "#ce_code");
        bind(bindings, "(0 + (#ce_code - '§'))", "#ce_id");
        String marker = "(('%.12s' * #ce_header) = '" + BedrockTooltip.MARKER + "')";
        bind(bindings, "(" + marker + " and (#ce_id > 0) and (#ce_id < " + (styles + 1) + "))", "#ce_styled");
    }

    private static JsonObject vanilla(boolean touch, int styles) {
        JsonArray bindings = header(touch);
        bindStyle(bindings, styles);
        bind(bindings, "(not #ce_styled)", "#visible");

        JsonObject original = new JsonObject();
        original.addProperty("type", "panel");
        original.addProperty("allow_clipping", false);
        if (touch) {
            original.add("size", size("100%c"));
        }
        original.add("bindings", bindings);
        JsonArray children = new JsonArray(1);
        children.add(touch ? createObject("item_panel_image@common.item_panel_image", new JsonObject()) : desktopHover());
        original.add("controls", children);
        return original;
    }

    private static JsonObject label() {
        JsonObject label = new JsonObject();
        label.addProperty("type", "label");
        label.addProperty("text", "#text");
        label.addProperty("localize", false);
        label.addProperty("shadow", true);
        label.addProperty("layer", 1);
        label.add("size", size("default"));
        return label;
    }

    private static JsonObject defaultLabel(boolean touch, @Nullable String owner) {
        // 原版创造栏只有客户端提供的文本，直接保留名称、颜色和附加说明。
        JsonObject label = label();
        JsonArray text = new JsonArray(1);
        text.add(owner == null ? source(touch, "#text") : fromAncestor(owner, "#ce_raw", "#text"));
        label.add("bindings", whenVisible(text));
        return label;
    }

    private static JsonObject styledLabel(boolean touch, boolean layers, @Nullable String owner) {
        JsonObject label = label();
        JsonArray text;
        if (owner == null) {
            text = header(touch);
        } else {
            text = new JsonArray();
            text.add(fromAncestor(owner, "#ce_raw", "#ce_raw"));
            text.add(fromAncestor(owner, "#ce_header", "#ce_header"));
        }
        if (layers) {
            bindPrefix(text);
            bindName(text);
            JsonArray data;
            if (owner == null) {
                data = text.deepCopy();
            } else {
                data = new JsonArray();
                for (String field : new String[]{"#ce_raw", "#ce_hidden", "#ce_count", "#ce_valid", "#ce_name"}) {
                    data.add(fromAncestor("text", field, field));
                }
            }
            bind(data, "(('^' + #ce_hidden) - '§')", "#ce_icons");
            bind(data, "(" + ICON_START + " + (#ce_count * " + InlineIcon.ICON_DIGITS + "))", "#ce_layout");
            String records = "(('%.' + #ce_layout + 's') * #ce_icons)";
            String names = "(('%.' + (#ce_layout + " + InlineIcon.COUNT_DIGITS + ") + 's') * #ce_icons)";
            bind(data, "(0 + (" + names + " - " + records + "))", "#ce_name_count");
            // 客户端在 Lore 末尾另加说明时，保留顶部定位，避免把已有图标一起向下推。
            String end = "(#ce_raw + '!')";
            String tail = "(not ((" + end + " - '" + BedrockTooltip.LORE_END + "!') = " + end + "))";
            String layout = "(('%.' + (#ce_layout + " + BedrockTooltip.LAYOUT_DIGITS + ") + 's') * #ce_icons)";
            bind(data, "(" + tail + " * (0 + (" + layout + " - " + names + ")))", "#ce_expected");
            JsonArray children = new JsonArray(1);
            children.add(BedrockInlineIcons.layer(whenVisible(data), ICONS, "common.ce_tooltip_icon", true));
            label.add("controls", children);
            bindNamePadding(text);
            bind(text, "(#ce_raw - (#ce_hidden + '§r'))", "#ce_body");
            bind(text, "(#ce_valid * " + (HEADER_BYTES + ContainerTitleCodec.MAX_BYTES + NAME_END_BYTES) + ")", "#ce_cut");
            bind(text, "(('%.' + #ce_cut + 's') * (#ce_lead + #ce_first))", "#ce_remove");
            bind(text, "(#ce_pad + (#ce_body - #ce_remove))", "#text");
        } else {
            bind(text, "(#ce_raw - (#ce_header + '§r'))", "#text");
        }
        label.add("bindings", whenVisible(text));
        return label;
    }

    private static void bindPrefix(JsonArray text) {
        // 原有前缀在 8 个颜色码后直接复位。带图的前缀再写入两位数量和定长记录。
        bind(text, "((#ce_raw - (#ce_header + '§r')) = #ce_raw)", "#ce_extended");
        bind(text, stripFormats(72 + 3 * (InlineIcon.COUNT_DIGITS + BedrockTooltip.LAYOUT_DIGITS + BedrockTooltip.NAME_DIGITS + InlineIcon.MAX_IMAGES * InlineIcon.ICON_DIGITS)), "#ce_prefix");
        bind(text, "(" + HEADER_BYTES + " + (#ce_extended * " + (3 * InlineIcon.COUNT_DIGITS) + "))", "#ce_start");
        String count = "(('%.' + #ce_start + 's') * #ce_prefix)";
        bind(text, "(0 + (" + count + " - #ce_header - '§'))", "#ce_count");
        bind(text, "(#ce_start + (#ce_count * " + (3 * InlineIcon.ICON_DIGITS) + ") + (#ce_extended * " + (3 * BedrockTooltip.LAYOUT_DIGITS) + "))", "#ce_end");
        bind(text, "(('%.' + #ce_end + 's') * #ce_prefix)", "#ce_base");
        bind(text, "((#ce_raw - (#ce_base + '§r')) = #ce_raw)", "#ce_layered");
        bind(text, "(#ce_end + (#ce_layered * " + (3 * BedrockTooltip.NAME_DIGITS) + "))", "#ce_length");
        bind(text, "(('%.' + #ce_length + 's') * #ce_prefix)", "#ce_hidden");
    }

    private static void bindName(JsonArray bindings) {
        bind(bindings, "(('!' + (#ce_hidden - #ce_base)) - '§')", "#ce_meta");
        // 固定头部全是数字颜色码，剥离后只剩客户端追加的原生颜色和斜体。
        StringBuilder lead = new StringBuilder("(('%.").append(HEADER_BYTES).append("s' * #ce_raw)");
        for (char code = '0'; code <= '9'; code++) {
            lead.append(" - '§").append(code).append("'");
        }
        bind(bindings, lead.append(')').toString(), "#ce_lead");
        bind(bindings, "(#ce_raw - (#ce_lead + #ce_hidden + '§r'))", "#ce_clean");
        bind(bindings, nameField(1, 5), "#ce_stop");
        bind(bindings, "(#ce_stop + " + NAME_END_BYTES + ")", "#ce_through");
        bind(bindings, "(('%.' + #ce_stop + 's') * #ce_clean)", "#ce_name");
        bind(bindings, "(('%.' + #ce_through + 's') * #ce_clean)", "#ce_first");
        bind(bindings, "(#ce_layered and ((#ce_name + '" + BedrockTooltip.NAME_END + "') = #ce_first))", "#ce_valid");
    }

    private static void bindNamePadding(JsonArray bindings) {
        // 用十六像素的整块和一个 2..17 像素的尾字形撑开底框，不复制可见名称。
        int spacer = ContainerTitleLayout.SPACER_FIRST;
        String blocks = String.valueOf((char) (spacer + 14)).repeat(BedrockTooltip.MAX_NAME_WIDTH / 16);
        StringBuilder tail = new StringBuilder();
        for (int i = 0; i < 16; i++) {
            tail.append((char) (spacer + i));
        }
        bind(bindings, nameField(5, 7), "#ce_blocks");
        bind(bindings, nameField(7, 9), "#ce_tail");
        bind(bindings, "(3 * #ce_blocks)", "#ce_block_bytes");
        bind(bindings, "(3 * #ce_tail)", "#ce_remainder");
        bind(bindings, "(#ce_valid * " + (3 * (blocks.length() + 1)) + ")", "#ce_span");
        String block = "(('%.' + #ce_block_bytes + 's') * '" + blocks + "')";
        String end = "((('%.' + (#ce_remainder + 3) + 's') * '" + tail + "') - (('%.' + #ce_remainder + 's') * '" + tail + "'))";
        bind(bindings, "(('%.' + #ce_span + 's') * (" + block + " + " + end + "))", "#ce_pad");
    }

    private static String nameField(int start, int end) {
        return "(0 + (('%." + end + "s' * #ce_meta) - ('%." + start + "s' * #ce_meta)))";
    }

    private static JsonObject background(boolean touch, boolean layers, @Nullable String defaultId, @Nullable String owner) {
        boolean styled = defaultId == null;
        JsonObject text = styled ? styledLabel(touch, layers, owner) : defaultLabel(touch, owner);
        JsonObject frame = image("100%c + 24px", "text", text, BedrockTooltip.FRAME, defaultId);
        JsonObject background = image("100%c", "frame", frame, BedrockTooltip.BACKGROUND, defaultId);
        if (owner != null) {
            JsonArray bindings = new JsonArray(2);
            background.addProperty("visible", false);
            bindings.add(fromAncestor(owner, styled ? "#ce_styled" : "(not #ce_styled)", "#visible"));
            if (styled) {
                JsonArray border = new JsonArray(1);
                border.add(fromAncestor(owner, texture(BedrockTooltip.FRAME), "#texture"));
                frame.add("bindings", whenVisible(border));
                JsonObject texture = fromAncestor(owner, texture(BedrockTooltip.BACKGROUND), "#texture");
                texture.addProperty("binding_condition", "always_when_visible");
                bindings.add(texture);
            }
            background.add("bindings", bindings);
        } else if (styled) {
            frame.add("bindings", textureBindings(touch, BedrockTooltip.FRAME));
            if (touch) {
                JsonArray bindings = new JsonArray(2);
                bindings.add(fromSibling("vanilla", "#ce_styled", "#visible"));
                JsonObject texture = fromSibling("vanilla", texture(BedrockTooltip.BACKGROUND), "#texture");
                texture.addProperty("binding_condition", "always_when_visible");
                bindings.add(texture);
                background.addProperty("visible", false);
                background.add("bindings", bindings);
            } else {
                background.add("bindings", textureBindings(false, BedrockTooltip.BACKGROUND));
            }
        }
        if (touch) {
            background.addProperty("alpha", "$alpha_anim");
            background.addProperty("propagate_alpha", true);
        } else {
            background.addProperty("anchor_from", "bottom_middle");
            background.addProperty("anchor_to", "bottom_middle");
            background.add("offset", GsonHelper.createArray(0, -2 * CURSOR_GAP));
        }
        return background;
    }

    private static JsonArray textureBindings(boolean touch, String prefix) {
        JsonArray bindings = header(touch);
        bind(bindings, CODE, "#ce_code");
        bind(bindings, texture(prefix), "#texture");
        return whenVisible(bindings);
    }

    private static JsonObject cursor(JsonArray backgrounds, BedrockTooltipTextures textures) {
        JsonObject cursor = container("panel", "bounds", cursorBounds(backgrounds));
        cursor.addProperty("visible", false);
        cursor.addProperty("allow_clipping", false);
        cursor.add("size", GsonHelper.createArray(1, 1));
        if (textures.fallbackId() != null) {
            cursor.add("bindings", tooltipBindings(false, textures.styleCount()));
        } else {
            JsonArray visibility = new JsonArray(1);
            visibility.add(fromSibling("vanilla", "#ce_styled", "#visible"));
            cursor.add("bindings", visibility);
        }

        // 漏斗和发射器也使用 container_items，仅原版箱子系列和 CE 菜单采用九列。
        cursor.addProperty("$ce_chest|default", false);
        cursor.addProperty("$ce_inventory_y|default", 12);
        cursor.addProperty("$ce_hotbar_y|default", 69);
        cursor.addProperty("$ce_container_y|default", -53);
        cursor.addProperty("$ce_armor_y|default", -67);
        cursor.addProperty("$ce_sidebar|default", 0);
        JsonArray screens = new JsonArray();
        screens.add(chest("chest.large_chest_panel", -80, 39, 96));
        for (String panel : new String[]{"small_chest", "ender_chest", "shulker_box", "barrel"}) {
            screens.add(chest("chest." + panel + "_panel", -53, 12, 69));
        }
        // 与 BedrockGuiWriter 的面板及槽位中心对齐，菜单每增加一行，上下各扩展半格。
        for (int rows = 1; rows <= 6; rows++) {
            int halfGrid = rows * GRID_STEP / 2;
            screens.add(chest("ce_gui.container_" + rows, -31 - halfGrid, halfGrid - 18, halfGrid + 40));
        }
        JsonObject sidebar = new JsonObject();
        sidebar.addProperty("requires", "(($screen_content = 'loom.loom_panel') or ($screen_content = 'stonecutter.stonecutter_panel') or ($screen_content = 'trade2.screen_panel'))");
        sidebar.addProperty("$ce_sidebar", 75);
        screens.add(sidebar);
        cursor.add("variables", screens);
        return cursor;
    }

    private static JsonObject chest(String name, int containerY, int inventoryY, int hotbarY) {
        JsonObject screen = new JsonObject();
        screen.addProperty("requires", "($screen_content = '" + name + "')");
        screen.addProperty("$ce_chest", true);
        screen.addProperty("$ce_container_y", containerY);
        screen.addProperty("$ce_inventory_y", inventoryY);
        screen.addProperty("$ce_hotbar_y", hotbarY);
        return screen;
    }

    private static JsonObject cursorRenderer(JsonArray backgrounds) {
        // 原版渲染器按父面板的边界决定左右。限制定位面板的高度，背景底对齐，长说明只向上移出溢出的部分。
        JsonObject tooltip = new JsonObject();
        tooltip.addProperty("type", "panel");
        tooltip.add("controls", backgrounds);
        tooltip.addProperty("anchor_from", "top_middle");
        tooltip.addProperty("anchor_to", "top_middle");
        tooltip.add("size", size("100%cm"));
        tooltip.add("max_size", size("default", "100%"));
        tooltip.addProperty("layer", 50);
        JsonObject renderer = container("custom", "tooltip", tooltip);
        renderer.addProperty("renderer", "bundle_tooltip_renderer");
        renderer.add("size", size("100%cm", "100% - " + VERTICAL_RESERVE + "px"));
        renderer.addProperty("layer", 20);
        return renderer;
    }

    private static JsonObject cursorBounds(JsonArray backgrounds) {
        JsonObject bounds = container("panel", "bundle_cursor_tooltip", cursorRenderer(backgrounds));
        bounds.addProperty("allow_clipping", false);
        bounds.addProperty("anchor_from", "center");
        bounds.addProperty("anchor_to", "top_left");
        bounds.addProperty("use_anchored_offset", true);
        bounds.add("size", GsonHelper.createArray(1, 1));
        JsonObject properties = new JsonObject();
        properties.addProperty("#size_binding_x", 0.0);
        properties.addProperty("#size_binding_y", 0.0);
        properties.addProperty("#is_recipe_book_layout", false);
        bounds.add("property_bag", properties);
        bounds.addProperty("$ce_first_y|default", 40);
        bounds.addProperty("$ce_step|default", 0);
        bounds.addProperty("$ce_columns|default", 1);
        JsonArray layouts = new JsonArray();
        layouts.add(grid("($item_collection_name = 'inventory_items')", 9, "$ce_inventory_y"));
        layouts.add(grid("($item_collection_name = 'hotbar_items')", 9, "$ce_hotbar_y"));
        layouts.add(grid("($item_collection_name = 'armor_items')", 1, "$ce_armor_y"));
        layouts.add(grid("($ce_chest and ($item_collection_name = 'container_items'))", 9, "$ce_container_y"));
        bounds.add("variables", layouts);
        bounds.add("bindings", cursorBindings());
        return bounds;
    }

    private static JsonObject grid(String condition, int columns, String firstRowY) {
        JsonObject layout = new JsonObject();
        layout.addProperty("requires", condition);
        layout.addProperty("$ce_columns", columns);
        layout.addProperty("$ce_step", GRID_STEP);
        layout.addProperty("$ce_first_y", firstRowY);
        return layout;
    }

    private static JsonArray cursorBindings() {
        JsonArray bindings = collectionBindings("$item_collection_name");
        JsonObject recipe = new JsonObject();
        recipe.addProperty("binding_type", "global");
        recipe.addProperty("binding_name", "#is_recipe_book_layout");
        recipe.addProperty("ignored", "(not " + RECIPE_SCREEN + ")");
        bindings.add(recipe);
        bind(bindings, "(#ce_collection_index / $ce_columns)", "#ce_row");
        bind(bindings, "(#ce_collection_index - (#ce_row * $ce_columns))", "#ce_col");
        // 槽位没有屏幕尺寸绑定。按 440×240 参考视口估算，九列首格距中心 72 像素，配方书展开时右移 75。
        bind(bindings, "(" + FIRST_COLUMN_SPACE + " - $ce_sidebar - (#is_recipe_book_layout * 75) - (#ce_col * $ce_step))", "#ce_right");
        bind(bindings, "(" + FALLBACK_WIDTH + " + (($ce_step > 0) * (#ce_right - " + FALLBACK_WIDTH + ")))", "#size_binding_x");
        bind(bindings, "(" + (120 + VERTICAL_RESERVE) + " - $ce_first_y - (#ce_row * $ce_step))", "#size_binding_y");
        return whenVisible(bindings);
    }

    private static JsonObject desktopHover() {
        // 原生 hover_text_renderer 在部分版本忽略自身可见性，改用父容器切换。
        JsonObject hover = new JsonObject();
        hover.addProperty("layer", 29);
        JsonArray bindings = new JsonArray(1);
        bindings.add(source(false, "#hover_text"));
        hover.add("bindings", bindings);
        return createObject("hover_text@common.hover_text", hover);
    }

    private static JsonObject bundleVisibility() {
        JsonObject binding = new JsonObject();
        binding.addProperty("binding_name", "#show_persistent_bundle_hover_text");
        binding.addProperty("binding_name_override", "#visible");
        JsonArray bindings = new JsonArray(1);
        bindings.add(binding);
        return createObject("bindings", bindings);
    }

    private static JsonObject image(String size, String child, JsonObject content, String prefix, @Nullable String defaultId) {
        JsonObject image = container("image", child, content);
        image.addProperty("allow_clipping", false);
        image.addProperty("texture", defaultId == null ? "#texture" : prefix + defaultId);
        image.add("size", size(size));
        return image;
    }

    private static JsonObject container(String type, String child, JsonObject content) {
        JsonObject container = new JsonObject();
        container.addProperty("type", type);
        JsonArray children = new JsonArray(1);
        children.add(createObject(child, content));
        container.add("controls", children);
        return container;
    }

    private static JsonObject source(boolean touch, String target) {
        JsonObject binding = new JsonObject();
        if (touch) {
            binding.addProperty("binding_name", "#selected_hover_text");
        } else {
            binding.addProperty("binding_type", "collection");
            binding.addProperty("binding_collection_name", "$item_collection_name");
            binding.addProperty("binding_name", "$hover_text_binding_name");
        }
        binding.addProperty("binding_name_override", target);
        return binding;
    }

    private static String texture(String prefix) {
        // 先拼路径再去掉格式符，避免纯数字被 JSON UI 转为数值后丢失前导零。
        return "(('" + prefix + "' + #ce_code) - '§')";
    }

    private static JsonArray size(String value) {
        return size(value, value);
    }

    private static JsonArray size(String width, String height) {
        JsonArray size = new JsonArray(2);
        size.add(width);
        size.add(height);
        return size;
    }
}
