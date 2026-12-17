package net.momirealms.craftengine.core.font;

import org.jetbrains.annotations.NotNull;

public record ImageGlyph(@NotNull String font, int codepoint, int height, int ascent, @NotNull BedrockImageRenderMode renderMode) {
}
