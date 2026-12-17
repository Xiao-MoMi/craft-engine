package net.momirealms.craftengine.bedrock.geyser;

import net.momirealms.craftengine.bedrock.geyser.glyph.GeyserGlyphData;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public final class CraftEngineBedrockImages {
    private static volatile GeyserGlyphData current = GeyserGlyphData.EMPTY;

    private CraftEngineBedrockImages() {
    }

    static void load(GeyserGlyphData glyphs) {
        current = glyphs;
    }

    @Nullable
    public static BedrockImage resolve(@NotNull String font, int codepoint) {
        return current.bedrockImage(font, codepoint);
    }
}
