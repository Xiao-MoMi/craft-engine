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
    private final JsonArray largeRoutes = new JsonArray();
    private final JsonArray smallRoutes = new JsonArray();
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
        String matchesTitle = BedrockContainerTitle.chestCondition(rows);
        JsonArray screenRoutes = rows <= 3 ? this.smallRoutes : this.largeRoutes;
        JsonObject route = new JsonObject();
        route.addProperty("requires", "($desktop_screen and " + matchesTitle + ")");
        route.addProperty("$screen_content", "ce_gui." + id);
        screenRoutes.add(route);
        if (this.pocketClassicMenus) {
            JsonObject pocket = route.deepCopy();
            pocket.addProperty("requires", "($pocket_screen and " + matchesTitle + ")");
            classicPocketBackground(pocket);
            screenRoutes.add(pocket);
        }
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
        this.controls.add(id, panel);
    }

    public void write(Path root) throws IOException {
        if (this.largeRoutes.isEmpty()) {
            return;
        }
        Path ui = root.resolve("ui");
        Files.createDirectories(ui.resolve("ce"));
        this.controls.add("native_background@common.dialog_background_opaque", BedrockContainerTitle.nativeBackground());
        GsonHelper.writeJsonFile(this.controls, ui.resolve("ce/menus.json"));
        GsonHelper.writeJsonFile(this.chestScreens(), ui.resolve("chest_screen.json"));
        new BedrockNativeMenus(this.pocketClassicMenus).write(ui);
        GsonHelper.writeJsonFile(createObject("ui_defs", createArray("ui/ce/menus.json")), ui.resolve("_ui_defs.json"));
    }

    private JsonObject chestScreens() {
        JsonObject chest = new JsonObject();
        chest.addProperty("namespace", "chest");
        chest.add("large_chest_screen", screenPatch(this.largeRoutes, 4));
        JsonObject smallChest = screenPatch(this.smallRoutes, 1);
        chest.add("small_chest_screen", smallChest);
        chest.add("barrel_screen", smallChest);
        chest.add("ender_chest_screen", smallChest);
        chest.add("shulker_box_screen", smallChest);
        return chest;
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
