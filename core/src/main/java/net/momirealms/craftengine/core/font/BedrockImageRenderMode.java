package net.momirealms.craftengine.core.font;

import net.momirealms.craftengine.core.plugin.config.ConfigKeys;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import org.jetbrains.annotations.Nullable;

public enum BedrockImageRenderMode {
    GLYPH, IMAGE, BOTH;

    private static final String[] RENDER_MODE = ConfigKeys.of("render_mode");
    private static final String[] UI_IMAGE = ConfigKeys.of("ui_image");

    @Nullable
    static BedrockImageRenderMode read(@Nullable ConfigSection bedrock) {
        if (bedrock == null) {
            return null;
        }
        BedrockImageRenderMode mode = bedrock.getEnum(RENDER_MODE, BedrockImageRenderMode.class);
        if (mode != null) {
            return mode;
        }
        return bedrock.getValue(UI_IMAGE, value -> value.getAsBoolean() ? IMAGE : GLYPH);
    }

    public BedrockImageRenderMode merge(BedrockImageRenderMode other) {
        return this == other ? this : BOTH;
    }
}
