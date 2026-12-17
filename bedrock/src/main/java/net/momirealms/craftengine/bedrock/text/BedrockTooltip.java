package net.momirealms.craftengine.bedrock.text;

import java.util.List;
import java.util.Locale;

public final class BedrockTooltip {
    public static final int MAX_STYLES = 9999;
    public static final String MARKER = "§0§8§0§7";
    public static final String BACKGROUND = "textures/ce_tooltip/bg_";
    public static final String FRAME = "textures/ce_tooltip/frame_";
    public static final String DEFAULT_STYLE = "";
    public static final int MAX_IMAGES = 8;
    public static final int OFFSET_BIAS = 5000;
    public static final int NAME_LENGTH = 4;
    public static final int ICON_DIGITS = 16 + 2 * NAME_LENGTH;
    private static final int STYLE_END = MARKER.length() + 8;

    private BedrockTooltip() {
    }

    public static String id(int style) {
        return String.format(Locale.ROOT, "%04d", style);
    }

    public static String prefix(int style) {
        String digits = id(style);
        StringBuilder prefix = new StringBuilder(MARKER);
        for (int i = 0; i < digits.length(); i++) {
            prefix.append('§').append(digits.charAt(i));
        }
        return prefix.append("§r").toString();
    }

    public record Icon(int x, int y, String descriptor) {
    }

    public static String withImages(String prefix, List<Icon> images) {
        if (images.isEmpty()) {
            return prefix;
        }
        if (images.size() > MAX_IMAGES) {
            return null;
        }
        // 元数据仅用有效的颜色码，原版手持物品提示不会显示坐标或贴图路径。
        StringBuilder output = new StringBuilder(prefix.length() + 2 + images.size() * ICON_DIGITS * 2);
        output.append(prefix, 0, STYLE_END).append('§').append(images.size());
        for (Icon icon : images) {
            String value = icon.descriptor;
            int name = value.lastIndexOf('/') + 1;
            if (icon.x < -OFFSET_BIAS || icon.x >= OFFSET_BIAS || icon.y < -OFFSET_BIAS || icon.y >= OFFSET_BIAS
                    || value.length() - name > NAME_LENGTH) {
                return null;
            }
            digits(output, icon.x + OFFSET_BIAS, 1000);
            digits(output, icon.y + OFFSET_BIAS, 1000);
            int width = GuiGlyphImage.DIMENSION_BYTES;
            digits(output, Integer.parseInt(value, 0, width, 10), 1000);
            digits(output, Integer.parseInt(value, width, width * 2, 10), 1000);
            // 贴图名为 36 进制，00 表示补位，01..36 对应 0..z。
            for (int i = 0; i < NAME_LENGTH; i++) {
                int digit = name + i < value.length() ? Character.digit(value.charAt(name + i), 36) + 1 : 0;
                digits(output, digit, 10);
            }
        }
        return output.append("§r").toString();
    }

    private static void digits(StringBuilder output, int value, int divisor) {
        for (; divisor > 0; divisor /= 10) {
            output.append('§').append((char) ('0' + value / divisor % 10));
        }
    }

    public static int prefixLength(String name) {
        if (!name.startsWith(MARKER) || name.length() < STYLE_END + 2) {
            return 0;
        }
        int end = STYLE_END;
        if (!name.startsWith("§r", end)) {
            int count = name.charAt(end + 1) - '0';
            if (count < 1 || count > MAX_IMAGES) {
                return 0;
            }
            end += 2 + 2 * ICON_DIGITS * count;
            if (!name.startsWith("§r", end)) {
                return 0;
            }
        }
        for (int i = MARKER.length(); i < end; i += 2) {
            if (name.charAt(i) != '§' || name.charAt(i + 1) < '0' || name.charAt(i + 1) > '9') {
                return 0;
            }
        }
        return end + 2;
    }
}
