package net.momirealms.craftengine.bedrock.text;

import java.util.List;

public record PlayerListText(String plain, List<Line> lines) {
    public static final PlayerListText EMPTY = new PlayerListText("");

    public PlayerListText(String plain) {
        this(plain, List.of());
    }

    public boolean hasImages() {
        return !this.lines.isEmpty();
    }

    public boolean isEmpty() {
        return this.plain.isEmpty() && this.lines.isEmpty();
    }

    public record Line(String text, String fallback, int width, List<Image> images) {
    }

    public record Image(int halfX, int y, String descriptor) {
    }
}
