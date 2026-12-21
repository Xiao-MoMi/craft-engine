package net.momirealms.craftengine.bedrock.text;

import java.util.List;

public record PlayerListText(String plain, List<Line> lines) {
    public static final PlayerListText EMPTY = new PlayerListText("");

    public PlayerListText(String plain) {
        this(plain, List.of());
    }

    public boolean positioned() {
        return !this.lines.isEmpty();
    }

    public boolean isEmpty() {
        return this.plain.isEmpty() && this.lines.isEmpty();
    }

    public record Line(
            String text,
            String fallback,
            int width,
            int textWidth,
            int fallbackWidth,
            List<Image> images,
            List<Layer> layers
    ) {
    }

    public record Image(int halfX, int y, String descriptor) {
    }

    public record Layer(int halfX, int baseline, String marker, String text, int bytes) {
        public static Layer of(ContainerTitleLayout.MeasuredLayout layout, int index, String text) {
            int baseline = layout.baselines() == null ? 0 : layout.baselines()[index];
            int bytes = ContainerTitleCodec.POSITION_MARKER_BYTES + ContainerTitleCodec.X_BYTES + ContainerTitleCodec.Y_BYTES + ContainerTitleCodec.utf8Length(text, 0);
            return new Layer(layout.halfLeft()[index], baseline, ContainerTitleCodec.layerMarker(layout, index), text, bytes);
        }
    }
}
