package net.momirealms.craftengine.bedrock.text;

import java.util.List;

public final class ChatImages {
    public static final String MARKER = "§0§7§1§5";

    private ChatImages() {
    }

    public static String withImages(List<InlineIcon> images, String text) {
        if (images.isEmpty()) {
            return text;
        }
        StringBuilder output = InlineIcon.prefix(MARKER, MARKER.length(), images, 0);
        return output == null ? null : output.append("§r").toString() + text;
    }
}
