package net.momirealms.craftengine.core.pack.bedrock.gui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.core.util.GsonHelper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static net.momirealms.craftengine.core.pack.bedrock.gui.BedrockMenuControls.*;
import static net.momirealms.craftengine.core.util.GsonHelper.createArray;
import static net.momirealms.craftengine.core.util.GsonHelper.createObject;

public final class BedrockGuiWriter {
    private final JsonObject controls = new JsonObject();
    private final JsonArray smallRoutes = new JsonArray(3);
    private final JsonArray largeRoutes = new JsonArray(3);
    private final boolean pocketClassicMenus;

    BedrockGuiWriter(boolean images, boolean pocketClassicMenus) {
        this.pocketClassicMenus = pocketClassicMenus;
        this.controls.addProperty("namespace", "ce_gui");
        JsonObject empty = new JsonObject();
        empty.addProperty("type", "panel");
        this.controls.add("empty", empty);
        JsonObject slot = new JsonObject();
        slot.addProperty("$item_collection_name", "container_items");
        slot.addProperty("$background_images", "ce_gui.empty");
        this.controls.add("slot@common.container_item", slot);
        this.controls.add("title_layer", BedrockContainerTitle.layerTemplate(images));
    }

    public void add(int rows, String texture) {
        String id = "container_" + rows;
        JsonArray routes = rows <= 3 ? this.smallRoutes : this.largeRoutes;
        JsonObject route = new JsonObject();
        route.addProperty("requires", BedrockContainerTitle.chestCondition(rows));
        route.addProperty("$ce_selected_panel", "ce_gui." + id);
        routes.add(route);
        this.addPanel(id, rows, texture);
    }

    private void addPanel(String id, int rows, String texture) {
        int height = chestHeight(rows);
        int gridHeight = rows * SLOT_SIZE;
        JsonArray content = new JsonArray(11);
        JsonObject background = position(0, 0, WIDTH, height);
        background.addProperty("type", "image");
        background.addProperty("texture", texture);
        background.addProperty("layer", 0);
        content.add(createObject("background", background));
        content.add(createObject("title_layers", BedrockContainerTitle.chestLayers(rows)));
        JsonObject frame = new JsonObject();
        frame.addProperty("$dialog_background", "ce_gui.empty");
        frame.addProperty("$show_divider", false);
        frame.addProperty("layer", 30);
        content.add(createObject("frame@common.common_panel", frame));
        // The 18px cells include a one-pixel border around Java's 16px item render area.
        content.add(createObject("container", grid(7, 17, rows, "container_items", "ce_gui.slot")));
        content.add(createObject("inventory", grid(7, gridHeight + 30, 3, "inventory_items", "common.grid_item_for_inventory")));
        content.add(createObject("hotbar", grid(7, gridHeight + 88, 1, "hotbar_items", "common.grid_item_for_hotbar")));
        JsonObject label = position(8, gridHeight + 20, 9 * SLOT_SIZE, 10);
        label.addProperty("text", "container.inventory");
        label.addProperty("layer", 5);
        content.add(createObject("inventory_label@common.section_heading_label", label));
        content.add(createObject("inventory_take_progress_icon_button@common.inventory_take_progress_icon_button", new JsonObject()));
        JsonObject flying = new JsonObject();
        flying.addProperty("layer", 40);
        content.add(createObject("flying_item_renderer@common.flying_item_renderer", flying));
        content.add(createObject("inventory_selected_icon_button@common.inventory_selected_icon_button", new JsonObject()));
        content.add(createObject("gamepad_cursor@common.gamepad_cursor_button", new JsonObject()));

        JsonObject root = new JsonObject();
        root.add("size", createArray(WIDTH, height));
        root.add("controls", content);
        JsonArray children = new JsonArray(4);
        children.add(createObject("container_gamepad_helpers@common.container_gamepad_helpers", new JsonObject()));
        children.add(createObject("selected_item_details_factory@common.selected_item_details_factory", new JsonObject()));
        children.add(createObject("item_lock_notification_factory@common.item_lock_notification_factory", new JsonObject()));
        children.add(createObject("root_panel@common.root_panel", root));
        JsonObject panel = new JsonObject();
        panel.addProperty("type", "panel");
        panel.add("controls", children);
        int halfGrid = gridHeight / 2;
        BedrockTooltipUi.chestOffsets(panel, -31 - halfGrid, halfGrid - 18, halfGrid + 40);
        this.controls.add(id, panel);
    }

    public void write(Path root) throws IOException {
        if (this.largeRoutes.isEmpty()) {
            return;
        }
        Path ui = root.resolve("ui");
        Files.createDirectories(ui.resolve("ce"));
        this.controls.add("small_chest", chestPanel(this.smallRoutes));
        this.controls.add("large_chest", chestPanel(this.largeRoutes));
        this.controls.add("native_background@common.dialog_background_opaque", BedrockContainerTitle.nativeBackground());
        GsonHelper.writeJsonFile(this.controls, ui.resolve("ce/menus.json"));
        GsonHelper.writeJsonFile(this.chestScreens(), ui.resolve("chest_screen.json"));
        GsonHelper.writeJsonFile(pocketChests(), ui.resolve("pocket_containers.json"));
        new BedrockNativeMenus(this.pocketClassicMenus).write(ui);
        GsonHelper.writeJsonFile(createObject("ui_defs", createArray("ui/ce/menus.json")), ui.resolve("_ui_defs.json"));
    }

    private JsonObject chestScreens() {
        JsonObject chest = new JsonObject();
        chest.addProperty("namespace", "chest");
        chest.add("large_chest_screen", this.chestScreen("large_chest", 4));
        JsonObject smallChest = this.chestScreen("small_chest", 1);
        chest.add("small_chest_screen", smallChest);
        chest.add("barrel_screen", smallChest);
        chest.add("ender_chest_screen", smallChest);
        chest.add("shulker_box_screen", smallChest);
        return chest;
    }

    private static JsonObject pocketChests() {
        JsonObject pocket = new JsonObject();
        pocket.addProperty("namespace", "pocket_containers");
        JsonObject small = pocketChestPanel(1);
        pocket.add("small_chest_panel", small);
        pocket.add("ender_chest_panel", small);
        pocket.add("large_chest_panel", pocketChestPanel(4));
        return pocket;
    }

    private static JsonObject pocketChestPanel(int firstRow) {
        // Pocket 按屏幕宽度自动换行。只缩减 Geyser 补齐的槽位，完整箱子和无前缀标题沿用原版容量。
        JsonArray sizes = new JsonArray(2);
        for (int rows = firstRow; rows < firstRow + 2; rows++) {
            JsonObject size = new JsonObject();
            size.addProperty("requires", BedrockContainerTitle.geyserRowCondition(rows));
            size.addProperty("$container_size", rows * 9);
            sizes.add(size);
        }
        return createObject("variables", sizes);
    }

    private JsonObject chestScreen(String name, int firstRow) {
        JsonObject route = new JsonObject();
        route.addProperty("requires", BedrockContainerTitle.screenCondition(this.pocketClassicMenus));
        route.addProperty("$screen_content", "ce_gui." + name);
        JsonArray routes = createArray(route);
        if (this.pocketClassicMenus) {
            JsonObject pocket = new JsonObject();
            pocket.addProperty("requires", "($pocket_screen and " + BedrockContainerTitle.VALID_TITLE + ")");
            classicPocketBackground(pocket);
            routes.add(pocket);
        }
        return screenPatch(routes, firstRow);
    }

    private static JsonObject chestPanel(JsonArray routes) {
        // 多次设置 $screen_content 会使最后一行覆盖前面的行。每组只创建一个控件，按标题选择模板。
        JsonObject panel = new JsonObject();
        panel.addProperty("type", "panel");
        panel.addProperty("$ce_selected_panel|default", "ce_gui.empty");
        panel.add("variables", routes);
        panel.add("controls", createArray(createObject("active_panel@$ce_selected_panel", new JsonObject())));
        return panel;
    }

    private static JsonObject grid(int x, int y, int rows, String collection, String template) {
        JsonObject grid = position(x, y, 9 * SLOT_SIZE, rows * SLOT_SIZE);
        grid.addProperty("type", "grid");
        grid.addProperty("layer", 5);
        grid.add("grid_dimensions", createArray(9, rows));
        grid.addProperty("grid_item_template", template);
        grid.addProperty("collection_name", collection);
        // The Java background already contains the cell artwork; keep the native slot input and overlays.
        grid.addProperty("$background_images", "ce_gui.empty");
        return grid;
    }
}
