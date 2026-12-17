package net.momirealms.craftengine.bedrock.text;

import java.util.ArrayList;
import java.util.List;

public final class PlayerListOverlays {
    public static final int MAX_ELEMENTS = 256;
    public static final int COUNT_BYTES = 3;
    public static final int OFFSET_BYTES = 4;
    public static final int HEADER_BYTES = COUNT_BYTES * 2 + OFFSET_BYTES;
    public static final int LAYER_ENTRY_BYTES = 2 * OFFSET_BYTES;
    public static final int POSITION_BYTES = ContainerTitleCodec.X_BYTES;
    public static final int POSITION_BIAS = ContainerTitleCodec.X_BIAS;
    public static final int TEXTURE_BYTES = 7;
    public static final int ENTRY_BYTES = POSITION_BYTES * 2 + GuiGlyphImage.DIMENSION_BYTES * 2 + TEXTURE_BYTES;
    private static final int DIMENSIONS = GuiGlyphImage.DIMENSION_BYTES * 2;

    private final StringBuilder records = new StringBuilder();
    private final StringBuilder offsets = new StringBuilder(0);
    private final StringBuilder contents = new StringBuilder(0);
    private int startBytes;
    private int bytes;
    private int elementLimit;
    private int byteLimit;
    private int remaining = MAX_ELEMENTS;
    private int availableBytes = ContainerTitleCodec.MAX_BYTES;
    private final List<Mode> modes = new ArrayList<>();
    private int next;

    private enum Mode {
        LAYERS, IMAGES, FALLBACK
    }

    boolean sameBudget(PlayerListOverlays previous) {
        return this.elementLimit == previous.remaining && this.byteLimit == previous.availableBytes;
    }

    void resetBudget(PlayerListOverlays previous) {
        this.elementLimit = previous.remaining;
        this.byteLimit = previous.availableBytes;
        this.remaining = this.elementLimit;
        this.availableBytes = this.byteLimit;
        this.modes.clear();
    }

    boolean sameStart(PlayerListOverlays previous) {
        return this.startBytes == previous.startBytes + previous.bytes;
    }

    void resetPlacement(PlayerListOverlays previous) {
        // 坐标越界的行可能在预留后回退，索引必须从实际输出的字节数开始。
        this.startBytes = previous.startBytes + previous.bytes;
        this.bytes = 0;
        this.next = 0;
        this.records.setLength(0);
        this.offsets.setLength(0);
        this.contents.setLength(0);
    }

    // 按最终绘制顺序预留容量，先确定降级后的列宽，再用整表坐标输出同一批内容。
    int reserve(PlayerListText.Line line) {
        if (!line.layers().isEmpty() && line.layers().size() <= this.remaining) {
            int available = this.availableBytes;
            for (PlayerListText.Layer layer : line.layers()) {
                available -= layer.bytes();
            }
            if (available >= 0) {
                this.availableBytes = available;
                this.remaining -= line.layers().size();
                this.modes.add(Mode.LAYERS);
                return line.width();
            }
        }
        if (line.images().size() <= this.remaining) {
            this.remaining -= line.images().size();
            this.modes.add(Mode.IMAGES);
            return line.textWidth();
        }
        this.modes.add(Mode.FALLBACK);
        return line.fallbackWidth();
    }

    int nextWidth(PlayerListText.Line line) {
        return switch (this.modes.get(this.next)) {
            case LAYERS -> line.width();
            case IMAGES -> line.textWidth();
            case FALLBACK -> line.fallbackWidth();
        };
    }

    String place(PlayerListText.Line line, int x, int row) {
        Mode mode = this.modes.get(this.next++);
        if (mode == Mode.LAYERS) {
            return this.placeLayers(line.layers(), x, row) ? "" : line.fallback();
        }
        if (mode == Mode.FALLBACK) {
            return line.fallback();
        }
        List<PlayerListText.Image> images = line.images();
        if (images.isEmpty()) {
            return line.text();
        }
        int start = this.records.length();
        for (PlayerListText.Image image : images) {
            long halfX = POSITION_BIAS + 2L * x + image.halfX();
            long top = POSITION_BIAS + (long) row * PlayerListFrame.ROW_HEIGHT + image.y();
            String descriptor = image.descriptor();
            int padding = TEXTURE_BYTES - (descriptor.length() - GuiGlyphImage.TEXTURE_START);
            if (halfX < 0 || halfX >= POSITION_BIAS * 2 || top < 0 || top >= POSITION_BIAS * 2 || padding < 0 || padding >= TEXTURE_BYTES) {
                this.records.setLength(start);
                return line.fallback();
            }
            // 只传 base36 纹理编号，图片共用的目录由客户端补齐。定长记录可按集合下标直接读取。
            ContainerTitleCodec.appendNumber(this.records, (int) halfX, 100000);
            ContainerTitleCodec.appendNumber(this.records, (int) top, 100000);
            this.records.append(descriptor, 0, DIMENSIONS);
            this.records.append(descriptor, GuiGlyphImage.TEXTURE_START, descriptor.length()).repeat('|', padding);
        }
        return line.text();
    }

    private boolean placeLayers(List<PlayerListText.Layer> layers, int x, int row) {
        long halfX = ContainerTitleCodec.X_BIAS + 2L * x;
        long top = (long) row * PlayerListFrame.ROW_HEIGHT;
        for (PlayerListText.Layer layer : layers) {
            long position = halfX + layer.halfX();
            if (position < 0 || position >= ContainerTitleCodec.X_BIAS * 2) {
                return false;
            }
        }
        for (PlayerListText.Layer layer : layers) {
            ContainerTitleCodec.appendNumber(this.offsets, this.startBytes + this.bytes);
            this.bytes += layer.bytes();
            ContainerTitleCodec.appendNumber(this.offsets, this.startBytes + this.bytes);
            ContainerTitleCodec.appendPosition(this.contents, layer.marker(), (int) (halfX + layer.halfX()), layer.baseline() - top);
            this.contents.append(layer.text());
        }
        return true;
    }

    static StringBuilder begin(String rulers, int bodyLength, PlayerListOverlays header, PlayerListOverlays table, PlayerListOverlays footer) {
        int records = header.records.length() + table.records.length() + footer.records.length();
        int offsets = header.offsets.length() + table.offsets.length() + footer.offsets.length();
        int contents = header.contents.length() + table.contents.length() + footer.contents.length();
        StringBuilder out = new StringBuilder(rulers.length() + HEADER_BYTES + records + offsets + contents + bodyLength);
        out.append(rulers);
        if (records == 0 && offsets == 0) {
            return out.repeat('0', HEADER_BYTES);
        }
        // 三段独立布局，传输时仍按图片记录、图层索引、图层正文的顺序合并。
        ContainerTitleCodec.appendNumber(out, records / ENTRY_BYTES, 100);
        ContainerTitleCodec.appendNumber(out, offsets / LAYER_ENTRY_BYTES, 100);
        ContainerTitleCodec.appendNumber(out, header.bytes + table.bytes + footer.bytes);
        out.append(header.records).append(table.records).append(footer.records);
        if (offsets != 0) {
            out.append(header.offsets).append(table.offsets).append(footer.offsets);
            out.append(header.contents).append(table.contents).append(footer.contents);
        }
        return out;
    }
}
