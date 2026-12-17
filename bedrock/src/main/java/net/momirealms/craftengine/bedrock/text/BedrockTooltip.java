package net.momirealms.craftengine.bedrock.text;

import java.util.Locale;

public final class BedrockTooltip {
    public static final int MAX_STYLES = 9999;
    public static final String MARKER = "§0§8§0§7";
    public static final String BACKGROUND = "textures/ce_tooltip/bg_";
    public static final String FRAME = "textures/ce_tooltip/frame_";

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
}
