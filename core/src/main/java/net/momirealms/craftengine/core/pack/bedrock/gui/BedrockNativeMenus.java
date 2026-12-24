package net.momirealms.craftengine.core.pack.bedrock.gui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.core.util.GsonHelper;

import java.io.IOException;
import java.nio.file.Path;

import static net.momirealms.craftengine.core.pack.bedrock.gui.BedrockMenuControls.WIDTH;
import static net.momirealms.craftengine.core.pack.bedrock.gui.BedrockMenuControls.classicPocketBackground;
import static net.momirealms.craftengine.core.pack.bedrock.gui.BedrockMenuControls.screenPatch;
import static net.momirealms.craftengine.core.util.GsonHelper.createArray;
import static net.momirealms.craftengine.core.util.GsonHelper.createObject;

final class BedrockNativeMenus {
    private static final String BACKGROUND = "ce_gui.native_background";
    private final boolean pocketClassicMenus;
    private final String condition;

    BedrockNativeMenus(boolean pocketClassicMenus) {
        this.pocketClassicMenus = pocketClassicMenus;
        String match = BedrockContainerTitle.nativeCondition();
        this.condition = pocketClassicMenus ? match : "($desktop_screen and " + match + ")";
    }

    void write(Path ui) throws IOException {
        GsonHelper.writeJsonFile(this.redstoneScreens(), ui.resolve("redstone_screen.json"));
        this.writeStation(ui, "furnace", "furnace_label");
        this.writeStation(ui, "brewing_stand", "brewing_label");
        this.writeStation(ui, "enchanting", "enchanting_label");
        JsonObject trade = new JsonObject();
        trade.addProperty("namespace", "trade2");
        trade.add("villager_name_label", BedrockContainerTitle.tradeLabel());
        GsonHelper.writeJsonFile(trade, ui.resolve("trade_2_screen.json"));
    }

    private JsonObject nativeRoute() {
        JsonObject route = new JsonObject();
        route.addProperty("requires", this.condition);
        return route;
    }

    private JsonObject redstoneScreens() {
        JsonObject redstone = new JsonObject();
        redstone.addProperty("namespace", "redstone");
        for (String name : new String[]{"hopper", "dispenser", "dropper", "crafter"}) {
            JsonObject route = this.nativeRoute();
            route.addProperty("$dialog_background", BACKGROUND);
            route.addProperty("$screen_label", "ce_gui.empty");
            if (this.pocketClassicMenus) {
                boolean hopper = name.equals("hopper");
                // Pocket 的原生分支没有设置经典面板所需的网格参数。
                route.addProperty("$screen_content", name.equals("crafter") ? "redstone.panel_crafter" : "redstone.panel");
                classicPocketBackground(route);
                route.add("$screen_dimensions", createArray(WIDTH, hopper ? 133 : 166));
                route.add("$grid_dimensions", hopper ? createArray(5, 1) : createArray(3, 3));
                route.add("$grid_offset", createArray(0, hopper ? -7 : 0));
            }
            redstone.add(name + "_screen", screenPatch(createArray(route)));
        }
        return redstone;
    }

    private void writeStation(Path ui, String name, String label) throws IOException {
        JsonObject station = new JsonObject();
        station.addProperty("namespace", name);
        JsonObject route = this.nativeRoute();
        route.addProperty("$ce_layout", true);
        JsonArray routes = createArray(route);
        if (this.pocketClassicMenus) {
            route.addProperty("$screen_content", name + "." + name + "_panel");
        }
        if (name.equals("furnace")) {
            this.applyFurnaceLayout(station, routes);
        } else if (name.equals("brewing_stand")) {
            station.add("brewing_panel_top_half", BedrockContainerTitle.brewingTitle());
        } else {
            route.addProperty("$dialog_background", BACKGROUND);
        }
        JsonObject screen = screenPatch(routes);
        screen.addProperty("$ce_layout|default", false);
        station.add(name + "_screen", screen);
        JsonObject nativeLabel = new JsonObject();
        nativeLabel.addProperty("ignored", "$ce_layout");
        station.add(label, nativeLabel);
        GsonHelper.writeJsonFile(station, ui.resolve(name + "_screen.json"));
    }

    private void applyFurnaceLayout(JsonObject station, JsonArray routes) {
        // 配方书和熔炉各自有一张背景。只在右侧容器添加图层，高炉和烟熏炉继承同一面板。
        JsonObject right = new JsonObject();
        right.addProperty("requires", "$ce_layout");
        right.addProperty("$dialog_background", BACKGROUND);
        station.add("right_panel", createObject("variables", createArray(right)));
        if (this.pocketClassicMenus) {
            JsonObject pocket = new JsonObject();
            pocket.addProperty("requires", "($pocket_screen and " + this.condition + ")");
            pocket.add("$screen_button_mappings", furnaceButtons());
            routes.add(pocket);
        }
    }

    private static JsonArray furnaceButtons() {
        // Pocket 默认映射缺少经典配方书的切换布局、转移焦点与清空配方操作。
        JsonArray buttons = new JsonArray(28);
        buttons.add(button("menu_cancel", "menu_exit", "global"));
        buttons.add(button("menu_inventory_cancel", "menu_inventory_exit", "global"));
        for (String direction : new String[]{"menu_up", "menu_down", "menu_left", "menu_right"}) {
            JsonObject move = button(direction, direction, "global");
            move.addProperty("scope", "view");
            buttons.add(move);
        }
        buttons.add(button("menu_select", "cursor_drop_all", "pressed"));
        buttons.add(button("menu_secondary_select", "cursor_drop_one", "pressed"));
        buttons.add(button("menu_ok", "cursor_drop_all", "pressed"));
        JsonObject back = button("controller_back", "cursor_drop_all", "pressed");
        back.addProperty("ignored", "(not $is_ps4)");
        buttons.add(back);
        buttons.add(button("controller_select", "clear_hotbar_or_drop", "pressed"));
        buttons.add(button("controller_secondary_select", "cursor_drop_all", "pressed"));
        buttons.add(button("menu_clear", "menu_clear", "focused"));
        buttons.add(button("menu_tab_left", "left_panel_tab_decrement", "global"));
        buttons.add(button("menu_tab_right", "left_panel_tab_increment", "global"));
        buttons.add(button("menu_alternate_tab_left", "layout_increment", "global"));
        buttons.add(button("menu_alternate_tab_right", "layout_decrement", "global"));
        buttons.add(button("controller_secondary_select_left", "shift_pane_focus", "global"));
        buttons.add(button("controller_secondary_select_right", "clear_selected_recipe", "global"));
        for (int slot = 1; slot <= 9; slot++) {
            buttons.add(button("slot" + slot, "slot_" + slot, "global"));
        }
        return buttons;
    }

    private static JsonObject button(String from, String to, String type) {
        JsonObject button = new JsonObject();
        button.addProperty("from_button_id", "button." + from);
        button.addProperty("to_button_id", "button." + to);
        button.addProperty("mapping_type", type);
        return button;
    }
}
