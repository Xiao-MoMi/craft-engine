package net.momirealms.craftengine.bedrock.text;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

public record BedrockHeadPortrait(float width, float height, float offsetX, float offsetY) {
    public static final BedrockHeadPortrait DEFAULT = new BedrockHeadPortrait(16, 16, 0, 0);
    private static final double SLOT_UNIT_PERCENT = 100.0 / 16;
    private static final double CLIP_OFFSET_Y_PERCENT = 0.3 * SLOT_UNIT_PERCENT;
    private static final double CLIP_EXTRA_HEIGHT_PERCENT = 0.2 * SLOT_UNIT_PERCENT;

    public static BedrockHeadPortrait read(JsonArray values) {
        return new BedrockHeadPortrait(values.get(0).getAsFloat(), values.get(1).getAsFloat(), values.get(2).getAsFloat(), values.get(3).getAsFloat());
    }

    public JsonArray toJson() {
        JsonArray values = new JsonArray(4);
        values.add(this.width);
        values.add(this.height);
        values.add(this.offsetX);
        values.add(this.offsetY);
        return values;
    }

    public void applyToSlot(JsonObject panel) {
        panel.add("size", percentages(this.width * SLOT_UNIT_PERCENT, this.height * SLOT_UNIT_PERCENT + CLIP_EXTRA_HEIGHT_PERCENT));
        panel.add("offset", percentages(this.offsetX * SLOT_UNIT_PERCENT, this.offsetY * SLOT_UNIT_PERCENT + CLIP_OFFSET_Y_PERCENT));
        addRenderer(panel, 0, 52);
    }

    public static void addRenderer(JsonObject panel) {
        addRenderer(panel, -3, 51);
    }

    private static void addRenderer(JsonObject panel, double offsetX, double offsetY) {
        // 以裁切容器为基准缩放模型。模型保持居中锚点，不影响原版纸娃娃控件。
        JsonObject model = new JsonObject();
        model.addProperty("type", "custom");
        model.addProperty("renderer", "paper_doll_renderer");
        model.add("size", percentages(270, 738));
        model.add("offset", percentages(offsetX, offsetY));
        JsonObject portrait = new JsonObject();
        portrait.add("portrait", model);
        JsonArray controls = new JsonArray(1);
        controls.add(portrait);
        panel.addProperty("clips_children", true);
        panel.addProperty("propagate_alpha", true);
        panel.add("controls", controls);
    }

    private static JsonArray percentages(double x, double y) {
        JsonArray values = new JsonArray(2);
        values.add(x + "%");
        values.add(y + "%");
        return values;
    }
}
