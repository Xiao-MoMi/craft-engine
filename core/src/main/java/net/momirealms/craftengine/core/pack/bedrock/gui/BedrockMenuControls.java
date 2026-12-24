package net.momirealms.craftengine.core.pack.bedrock.gui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import static net.momirealms.craftengine.core.util.GsonHelper.createArray;

final class BedrockMenuControls {
    static final int WIDTH = 176;
    static final int SLOT_SIZE = 18;

    private BedrockMenuControls() {
    }

    static int chestHeight(int rows) {
        return 114 + rows * SLOT_SIZE;
    }

    static void classicPocketBackground(JsonObject route) {
        route.addProperty("$use_custom_pocket_toast", false);
        route.addProperty("$screen_bg_content", "common.screen_background");
        route.addProperty("$screen_background_alpha", 0.4);
    }

    static JsonObject screenPatch(JsonArray routes) {
        return screenPatch(routes, 0);
    }

    static JsonObject screenPatch(JsonArray routes, int firstRow) {
        JsonObject modification = new JsonObject();
        modification.addProperty("array_name", "variables");
        modification.addProperty("operation", "insert_back");
        modification.add("value", routes);
        JsonObject screen = new JsonObject();
        // Assignment unwraps the client's raw-text title object before expression evaluation.
        screen.addProperty("$ce_title", "$container_title");
        BedrockContainerTitle.screenHeader(screen, firstRow);
        screen.add("modifications", createArray(modification));
        return screen;
    }

    static JsonObject position(int x, int y, int width, int height) {
        JsonObject object = new JsonObject();
        object.addProperty("anchor_from", "top_left");
        object.addProperty("anchor_to", "top_left");
        object.add("offset", createArray(x, y));
        object.add("size", createArray(width, height));
        return object;
    }
}
