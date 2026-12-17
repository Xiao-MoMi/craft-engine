package net.momirealms.craftengine.bedrock.text;

import java.util.List;

public record InlineIcon(int x, int y, Image image, int textStart, int textLength) {
    public static final int MAX_IMAGES = 99;
    public static final int COUNT_DIGITS = 2;
    public static final int OFFSET_BIAS = 5000;
    public static final int NAME_LENGTH = 4;
    public static final int ICON_DIGITS = 16 + 2 * NAME_LENGTH;
    private static final ThreadLocal<StringBuilder> PREFIX = ThreadLocal.withInitial(StringBuilder::new);

    public InlineIcon(int x, int y, String descriptor) {
        this(x, y, descriptor, 0, 0);
    }

    public InlineIcon(int x, int y, String descriptor, int textStart, int textLength) {
        this(x, y, descriptor.isEmpty() ? null : Image.of(descriptor), textStart, textLength);
    }

    public InlineIcon(int x, int y, Image image) {
        this(x, y, image, 0, 0);
    }

    public String descriptor() {
        return this.image == null ? "" : this.image.descriptor;
    }

    static StringBuilder prefix(String marker, int length, List<InlineIcon> images, int extraDigits) {
        if (images.size() > MAX_IMAGES) {
            return null;
        }
        // 只复用长度受图片数量限制的颜色码前缀，不把聊天正文或物品名称保留在线程中。
        StringBuilder output = PREFIX.get();
        output.setLength(0);
        output.ensureCapacity(length + 2 * (COUNT_DIGITS + images.size() * ICON_DIGITS + extraDigits + 1));
        output.append(marker, 0, length);
        return append(output, images) ? output : null;
    }

    public static boolean append(StringBuilder output, List<InlineIcon> images) {
        if (images.size() > MAX_IMAGES) {
            return false;
        }
        digits(output, images.size(), 10);
        for (InlineIcon icon : images) {
            if (icon.x < -OFFSET_BIAS
                    || icon.x >= OFFSET_BIAS
                    || icon.y < -OFFSET_BIAS
                    || icon.y >= OFFSET_BIAS) {
                return false;
            }
            digits(output, icon.x + OFFSET_BIAS, 1000);
            digits(output, icon.y + OFFSET_BIAS, 1000);
            if (icon.image == null) {
                // 宽高为零的记录指向物品名称中的 UTF-8 片段，实际文字只在原名称中保留一份。
                output.repeat("§0", 8);
                digits(output, icon.textStart, 1000);
                digits(output, icon.textLength, 1000);
            } else if (icon.image.encoded.isEmpty()) {
                return false;
            } else {
                output.append(icon.image.encoded);
            }
        }
        return true;
    }

    public record Image(String descriptor, int width, int ascent, String encoded) {
        public static Image of(String descriptor) {
            int size = GuiGlyphImage.DIMENSION_BYTES;
            int width = Integer.parseInt(descriptor, 0, size, 10);
            int ascent = GuiGlyphImage.ascent(descriptor);
            int name = GuiGlyphImage.TEXTURE_START;
            if (descriptor.length() - name > NAME_LENGTH) {
                return new Image(descriptor, width, ascent, "");
            }
            StringBuilder output = new StringBuilder(2 * (ICON_DIGITS - 8));
            digits(output, width, 1000);
            digits(output, Integer.parseInt(descriptor, size, size * 2, 10), 1000);
            // 贴图名为 36 进制，00 表示补位，01..36 对应 0..z。
            for (int i = 0; i < NAME_LENGTH; i++) {
                int digit = name + i < descriptor.length() ? Character.digit(descriptor.charAt(name + i), 36) + 1 : 0;
                digits(output, digit, 10);
            }
            return new Image(descriptor, width, ascent, output.toString());
        }
    }

    static void digits(StringBuilder output, int value, int divisor) {
        for (; divisor > 0; divisor /= 10) {
            output.append('§').append((char) ('0' + value / divisor % 10));
        }
    }
}
