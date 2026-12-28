package net.momirealms.craftengine.bedrock.geyser.glyph;

import net.momirealms.craftengine.bedrock.text.ChatImages;
import net.momirealms.craftengine.bedrock.text.InlineIcon;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;

final class GeyserChatImages {
    // 客户端自行折行。图片越过安全宽度后，后续各行也不能再确定纵坐标。
    static final int MAX_IMAGE_RIGHT = 160;
    private static final int LINE_HEIGHT = 11;
    private static final byte[] HALF_ADVANCES = readWidths();

    private GeyserChatImages() {
    }

    @Nullable
    static String render(GeyserGlyphData glyphs, Object source, String legacy, String locale, boolean images) {
        GeyserInlineImages line = new GeyserInlineImages(glyphs, locale, images ? InlineIcon.MAX_IMAGES : 0, LINE_HEIGHT, true);
        if (!line.collect(source) || !line.matches(legacy, false)) {
            return null;
        }
        try {
            String rendered = line.replace(legacy, line.unicode() ? 2 : 1);
            if (line.overflow()) {
                return null;
            }
            return ChatImages.withImages(line.icons(), rendered);
        } catch (IllegalArgumentException | IndexOutOfBoundsException invalidDescriptor) {
            // 损坏的贴图描述符不能导致 Geyser 丢弃整条消息。
            return null;
        }
    }

    static float unicodeAdvance(int code, boolean bold, float fallback) {
        int width = code < HALF_ADVANCES.length ? HALF_ADVANCES[code] : 0;
        return width == 0 ? fallback : (width + (bold ? 1 : 0)) * 0.5f;
    }

    private static byte[] readWidths() {
        // 基岩 1.26.5203.0 实测普通字体。BMP 码点直接索引半像素进位，0 表示没有测量值。
        try (InputStream input = GeyserChatImages.class.getResourceAsStream("/internal/chat_unicode_widths.bin")) {
            return input == null ? new byte[0] : input.readAllBytes();
        } catch (IOException e) {
            return new byte[0];
        }
    }
}
