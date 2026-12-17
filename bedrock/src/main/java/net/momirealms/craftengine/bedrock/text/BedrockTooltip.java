package net.momirealms.craftengine.bedrock.text;

import java.util.List;
import java.util.Locale;

public final class BedrockTooltip {
    public static final int MAX_STYLES = 9999;
    public static final String MARKER = "§0§8§0§7";
    public static final String BACKGROUND = "textures/ce_tooltip/bg_";
    public static final String FRAME = "textures/ce_tooltip/frame_";
    public static final String DEFAULT_STYLE = "";
    public static final String LORE_END = "§0§8§7§0§r";
    public static final String NAME_END = "§0§8§0§6§r";
    public static final int NAME_DIGITS = 8;
    public static final int MAX_NAME_WIDTH = 512;
    public static final int STYLE_DIGITS = MARKER.length() / 2 + 4;
    public static final int LAYOUT_DIGITS = InlineIcon.COUNT_DIGITS + 4;
    private static final int STYLE_END = STYLE_DIGITS * 2;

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

    public static String withImages(String prefix, List<InlineIcon> images, int nameCount, int height) {
        return withImages(prefix, images, nameCount, height, null);
    }

    public record NameLayout(int bytes, int width) {
    }

    public static String withImages(String prefix, List<InlineIcon> images, int nameCount, int height, NameLayout name) {
        if (images.isEmpty()) {
            return prefix;
        }
        StringBuilder output = InlineIcon.prefix(prefix, STYLE_END, images, LAYOUT_DIGITS + (name == null ? 0 : NAME_DIGITS));
        if (output == null) {
            return null;
        }
        InlineIcon.digits(output, nameCount, 10);
        InlineIcon.digits(output, height, 1000);
        if (name != null) {
            InlineIcon.digits(output, name.bytes, 1000);
            int blocks = (name.width - 2) / 16;
            InlineIcon.digits(output, blocks, 10);
            InlineIcon.digits(output, name.width - blocks * 16 - 2, 10);
        }
        return output.append("§r").toString();
    }

    public static int prefixLength(String name) {
        if (!name.startsWith(MARKER) || name.length() < STYLE_END + 2) {
            return 0;
        }
        int end = STYLE_END;
        if (!name.startsWith("§r", end)) {
            if (name.length() < end + 2 * InlineIcon.COUNT_DIGITS) {
                return 0;
            }
            int count = (name.charAt(end + 1) - '0') * 10 + name.charAt(end + 3) - '0';
            if (count < 1 || count > InlineIcon.MAX_IMAGES) {
                return 0;
            }
            end += 2 * (InlineIcon.COUNT_DIGITS + InlineIcon.ICON_DIGITS * count + LAYOUT_DIGITS);
            if (!name.startsWith("§r", end)) {
                end += 2 * NAME_DIGITS;
                if (!name.startsWith("§r", end)) {
                    return 0;
                }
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
