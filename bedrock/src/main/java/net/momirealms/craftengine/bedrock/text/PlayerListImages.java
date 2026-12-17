package net.momirealms.craftengine.bedrock.text;

import java.util.List;

public final class PlayerListImages {
    public static final String PREFIX = PlayerListFrame.PREFIX + "~i/";
    public static final int MAX_IMAGES = 256;
    public static final int COUNT_BYTES = 3;
    public static final int POSITION_BYTES = 6;
    public static final int POSITION_BIAS = 500000;
    public static final int TEXTURE_BYTES = 7;
    public static final int ENTRY_BYTES = POSITION_BYTES * 2 + GuiGlyphImage.DIMENSION_BYTES * 2 + TEXTURE_BYTES;
    private static final int DIMENSIONS = GuiGlyphImage.DIMENSION_BYTES * 2;
    private static final int TEXTURE_START = DIMENSIONS + GuiGlyphImage.ASCENT_BYTES + GuiGlyphImage.DIRECTORY.length() + 1;

    private final StringBuilder records = new StringBuilder();

    String place(PlayerListText.Line line, int x, int row) {
        List<PlayerListText.Image> images = line.images();
        if (images.isEmpty()) {
            return line.text();
        }
        if (images.size() > MAX_IMAGES - this.records.length() / ENTRY_BYTES) {
            return line.fallback();
        }
        int start = this.records.length();
        for (PlayerListText.Image image : images) {
            long halfX = POSITION_BIAS + 2L * x + image.halfX();
            long top = POSITION_BIAS + (long) row * PlayerListFrame.ROW_HEIGHT + image.y();
            String descriptor = image.descriptor();
            int padding = TEXTURE_BYTES - (descriptor.length() - TEXTURE_START);
            if (halfX < 0 || halfX >= POSITION_BIAS * 2 || top < 0 || top >= POSITION_BIAS * 2 || padding < 0 || padding >= TEXTURE_BYTES) {
                this.records.setLength(start);
                return line.fallback();
            }
            // 只传 base36 纹理编号，图片共用的目录由客户端补齐。定长记录可按集合下标直接读取。
            ContainerTitleCodec.appendNumber(this.records, (int) halfX, 100000);
            ContainerTitleCodec.appendNumber(this.records, (int) top, 100000);
            this.records.append(descriptor, 0, DIMENSIONS);
            this.records.append(descriptor, TEXTURE_START, descriptor.length()).repeat('|', padding);
        }
        return line.text();
    }

    void appendHeader(StringBuilder out, String rulers) {
        if (this.records.isEmpty()) {
            out.append(rulers);
            return;
        }
        out.append(PREFIX).append(rulers, PlayerListFrame.ROW_PREFIX.length(), rulers.length());
        ContainerTitleCodec.appendNumber(out, this.records.length() / ENTRY_BYTES, 100);
        out.append(this.records);
    }
}
