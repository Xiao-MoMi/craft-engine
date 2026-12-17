package net.momirealms.craftengine.bedrock.text;

import java.util.List;

public final class PlayerListFrame {
    public static final String PREFIX = "CEtab/";
    public static final String ROW_PREFIX = PREFIX + "~b/";
    public static final int RULER_COUNT = 6;
    public static final int RULER_BYTES = 96;
    public static final int BODY_START = ROW_PREFIX.length() + RULER_COUNT * RULER_BYTES;
    public static final int ROW_HEIGHT = 9;
    public static final int COLUMN_GAP = 5;
    public static final int PING_LEVELS = 6;
    public static final int MAX_PLAYERS = 80;
    public static final int COLUMN_ROWS = 20;
    public static final int PING_FIRST = ContainerTitleLayout.SPACER_FIRST + ContainerTitleLayout.MAX_SPACER - 1;
    public static final int POSITION_STRIDE = 4096;

    private final FontData.Font font;
    private final boolean rowBackgrounds;
    private boolean showHeads;
    private final Banner header = new Banner();
    private final Banner footer = new Banner();
    private int nameWidth;
    private int scoreWidth;
    private boolean tableImages;
    private int tableLeft = -1;
    private String table = "";
    private int rulerCount = -1;
    private String rulers;
    private Layout last;

    public PlayerListFrame(FontData.Font font, boolean rowBackgrounds) {
        this.rowBackgrounds = rowBackgrounds;
        this.font = font;
    }

    public record Row(PlayerListText name, PlayerListText score, int ping, int nameWidth, int scoreWidth) {
    }

    public record Layout(String text, int left, int columnWidth, int height, int headerLines) {

        public boolean samePositions(Layout other) {
            return this.left == other.left && this.columnWidth == other.columnWidth && this.height == other.height && this.headerLines == other.headerLines;
        }

        public int headPosition(int index) {
            int headX = Math.min(POSITION_STRIDE - 1, this.left + index / this.height * this.columnWidth);
            return (this.headerLines + index % this.height) * ROW_HEIGHT * POSITION_STRIDE + headX;
        }
    }

    public Row measure(Row previous, String name, String score, int ping) {
        return this.measure(previous, new PlayerListText(name), new PlayerListText(score), ping);
    }

    public Row measure(Row previous, PlayerListText name, PlayerListText score, int ping) {
        boolean sameName = previous != null && previous.name.equals(name);
        boolean sameScore = previous != null && previous.score.equals(score);
        if (sameName && sameScore && previous.ping == ping) {
            return previous;
        }
        int nameWidth = sameName ? previous.nameWidth : width(this.font, name);
        int scoreWidth = sameScore ? previous.scoreWidth : width(this.font, score);
        return new Row(name, score, ping, nameWidth, scoreWidth);
    }

    public Layout encode(String header, String footer, List<Row> rows, boolean rowsChanged, boolean showHeads) {
        return this.encode(new PlayerListText(header), new PlayerListText(footer), rows, rowsChanged, showHeads);
    }

    public Layout encode(PlayerListText header, PlayerListText footer, List<Row> rows, boolean rowsChanged, boolean showHeads) {
        if (this.showHeads != showHeads) {
            this.showHeads = showHeads;
            rowsChanged = true;
        }
        boolean headerChanged = this.header.update(this.font, header);
        boolean footerChanged = this.footer.update(this.font, footer);
        if (this.last != null && !rowsChanged && !headerChanged && !footerChanged) {
            return this.last;
        }
        if (rowsChanged || this.last == null) {
            this.nameWidth = 0;
            this.scoreWidth = 0;
            this.tableImages = false;
            for (int i = 0; i < rows.size(); i++) {
                Row row = rows.get(i);
                this.nameWidth = Math.max(this.nameWidth, row.nameWidth);
                this.scoreWidth = Math.max(this.scoreWidth, row.scoreWidth);
                this.tableImages |= row.name.hasImages() || row.score.hasImages();
            }
        }
        int count = rows.size();
        int columns = Math.max(1, Math.ceilDiv(count, COLUMN_ROWS));
        int height = Math.ceilDiv(count, columns);
        int scoreSpace = this.scoreWidth == 0 ? 0 : (int) Math.ceil(this.font.advance(' ', false));
        int columnWidth = (this.showHeads ? 9 : 0) + this.nameWidth + scoreSpace + this.scoreWidth + 13 + COLUMN_GAP;
        int tableWidth = columns * columnWidth - COLUMN_GAP;
        int totalWidth = Math.max(tableWidth, Math.max(this.header.width, this.footer.width));
        int left = (totalWidth - tableWidth) / 2;
        PlayerListImages images = this.rowBackgrounds && (this.tableImages || header.hasImages() || footer.hasImages()) ? new PlayerListImages() : null;
        String top = this.header.centered(this.font, totalWidth, images, 0);
        // 带图的表格依赖页眉行数和当前帧剩余的图片容量，纯文本表格可以复用。
        if (rowsChanged || left != this.tableLeft || this.tableImages) {
            this.table = this.table(
                    rows,
                    columns,
                    height,
                    left,
                    scoreSpace,
                    columnWidth,
                    images
            );
            this.tableLeft = left;
        }
        String bottom = this.footer.centered(this.font, totalWidth, images, this.header.lines + height);
        String prefix = PREFIX;
        if (this.rowBackgrounds) {
            if (this.rulerCount != count || this.last == null || this.last.left != left
                    || this.last.columnWidth != columnWidth || this.last.headerLines != this.header.lines) {
                this.rulers = rulers(count, height, left, columnWidth, this.header.lines);
                this.rulerCount = count;
            }
            prefix = this.rulers;
        }
        StringBuilder text = new StringBuilder(prefix.length() + top.length() + this.table.length() + bottom.length());
        if (images == null) {
            text.append(prefix);
        } else {
            images.appendHeader(text, prefix);
        }
        int prefixLength = text.length();
        text.append(top).append(this.table).append(bottom);
        if (text.length() > prefixLength) {
            text.setLength(text.length() - 1);
        }
        this.last = new Layout(text.toString(), left, columnWidth, height, this.header.lines);
        return this.last;
    }

    private static String rulers(int count, int rows, int left, int width, int headerLines) {
        // Native labels measure these transparent glyphs with the same font and line spacing as the table.
        StringBuilder prefix = new StringBuilder(BODY_START).append(ROW_PREFIX);
        for (int i = 0; i < RULER_COUNT; i++) {
            int lines;
            int rulerWidth;
            if (i == 0) {
                lines = headerLines;
                rulerWidth = 2;
            } else if (i == 1) {
                lines = left > 1 ? 1 : 0;
                rulerWidth = left;
            } else {
                lines = Math.min(rows, count - (i - 2) * rows);
                rulerWidth = width;
            }
            int bytes = 0;
            if (lines > 0) {
                int breaks = Math.min(lines - 1, RULER_BYTES - 6);
                int maxWidth = (RULER_BYTES - breaks - (breaks == 0 ? 0 : 3)) / 3 * ContainerTitleLayout.MAX_SPACER;
                int start = prefix.length();
                pad(prefix, Math.min(rulerWidth, maxWidth));
                bytes = (prefix.length() - start) * 3;
                if (breaks > 0) {
                    prefix.repeat('\n', breaks).appendCodePoint(ContainerTitleLayout.SPACER_FIRST);
                    bytes += breaks + 3;
                }
            }
            prefix.repeat('|', RULER_BYTES - bytes);
        }
        return prefix.toString();
    }

    private String table(
            List<Row> rows,
            int columns,
            int height,
            int left,
            int scoreSpace,
            int columnWidth,
            PlayerListImages images
    ) {
        StringBuilder text = new StringBuilder(rows.size() * 32);
        for (int y = 0; y < height; y++) {
            pad(text, left);
            for (int x = 0; x < columns; x++) {
                int index = x * height + y;
                if (index >= rows.size()) {
                    break;
                }
                Row row = rows.get(index);
                if (this.showHeads) {
                    pad(text, 9);
                }
                int nameX = (left == 1 ? 0 : left) + x * columnWidth + (this.showHeads ? 9 : 0);
                int line = this.header.lines + y;
                text.append(cell(row.name, images, nameX, line)).append("§r");
                int gap = this.nameWidth - row.nameWidth + scoreSpace + this.scoreWidth - row.scoreWidth;
                int scoreX = nameX + row.nameWidth + gap + 1;
                if (row.scoreWidth > 0) {
                    pad(text, gap + 1);
                    text.append(cell(row.score, images, scoreX, line)).append("§r").appendCodePoint(PING_FIRST + PING_LEVELS + row.ping);
                } else {
                    // 负间距可以抵消图片的全部宽度。只叠加图片，保留空分数的延迟图标和间距。
                    if (row.score.hasImages() && images != null) {
                        images.place(row.score.lines().getFirst(), scoreX, line);
                    }
                    pad(text, gap + 2);
                    text.appendCodePoint(PING_FIRST + row.ping);
                }
                if (x + 1 < columns) {
                    pad(text, COLUMN_GAP);
                }
            }
            text.append('\n');
        }
        return text.toString();
    }

    private static String cell(PlayerListText value, PlayerListImages images, int x, int row) {
        if (!value.hasImages()) {
            return value.plain();
        }
        PlayerListText.Line line = value.lines().getFirst();
        return images == null ? line.fallback() : images.place(line, x, row);
    }

    private static final class Banner {
        private PlayerListText raw = PlayerListText.EMPTY;
        private int width;
        private int lines;
        private int centeredWidth = -1;
        private String formatted = "";

        private boolean update(FontData.Font font, PlayerListText raw) {
            if (this.raw.equals(raw)) {
                return false;
            }
            this.raw = raw;
            this.width = width(font, raw);
            this.centeredWidth = -1;
            return true;
        }

        private String centered(FontData.Font font, int width, PlayerListImages images, int firstRow) {
            if (this.raw.hasImages()) {
                this.lines = this.raw.lines().size();
                StringBuilder text = new StringBuilder();
                for (PlayerListText.Line line : this.raw.lines()) {
                    int x = (width - line.width()) / 2;
                    pad(text, x);
                    text.append(images == null ? line.fallback() : images.place(line, x == 1 ? 0 : x, firstRow)).append('\n');
                    firstRow++;
                }
                return text.toString();
            }
            if (this.centeredWidth == width) {
                return this.formatted;
            }
            this.centeredWidth = width;
            this.lines = 0;
            if (this.raw.isEmpty()) {
                this.formatted = "";
            } else {
                String rawText = this.raw.plain();
                StringBuilder text = new StringBuilder(rawText.length() + 16);
                int start = 0;
                int newline;
                do {
                    newline = rawText.indexOf('\n', start);
                    int end = newline < 0 ? rawText.length() : newline;
                    pad(text, (width - width(font, rawText, start, end)) / 2);
                    text.append(rawText, start, end).append('\n');
                    this.lines++;
                    start = end + 1;
                } while (newline >= 0);
                this.formatted = text.toString();
            }
            return this.formatted;
        }
    }

    private static void pad(StringBuilder out, int width) {
        if (width >= 2) {
            ContainerTitleLayout.appendSpacers(out, width);
        }
    }

    private static int width(FontData.Font font, PlayerListText value) {
        if (!value.hasImages()) {
            return width(font, value.plain(), 0, value.plain().length());
        }
        int max = 0;
        for (PlayerListText.Line line : value.lines()) {
            max = Math.max(max, line.width());
        }
        return max;
    }

    private static int width(FontData.Font font, String text, int start, int end) {
        float line = 0;
        float widest = 0;
        boolean bold = false;
        for (int index = start; index < end;) {
            int code = text.codePointAt(index);
            index += Character.charCount(code);
            if (code == '§' && index < end) {
                char format = text.charAt(index++);
                if (format == 'l') {
                    bold = true;
                } else if (format == 'r') {
                    bold = false;
                }
            } else if (code == '\n') {
                widest = Math.max(widest, line);
                line = 0;
            } else {
                line += font.advance(code, bold);
            }
        }
        return (int) Math.ceil(Math.max(widest, line));
    }

    public static int pingIcon(int latency) {
        if (latency < 0) {
            return 0;
        }
        if (latency < 150) {
            return 5;
        }
        if (latency < 300) {
            return 4;
        }
        if (latency < 600) {
            return 3;
        }
        if (latency < 1000) {
            return 2;
        }
        return 1;
    }
}
