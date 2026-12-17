package net.momirealms.craftengine.bedrock.text;

import java.util.Arrays;
import java.util.List;

public final class PlayerListFrame {
    public static final String PREFIX = "CEtab/~l/";
    public static final int RULER_COUNT = 6;
    public static final int RULER_BYTES = 96;
    public static final int HEADER_START = PREFIX.length() + RULER_COUNT * RULER_BYTES;
    public static final int ROW_HEIGHT = 9;
    public static final int COLUMN_GAP = 5;
    public static final int PING_LEVELS = 6;
    public static final int MAX_PLAYERS = 80;
    public static final int COLUMN_ROWS = 20;
    public static final int PING_FIRST = ContainerTitleLayout.SPACER_FIRST + ContainerTitleLayout.MAX_SPACER - 1;
    public static final int POSITION_STRIDE = 4096;
    private static final PlayerListOverlays EMPTY = new PlayerListOverlays();

    private final FontData.Font font;
    private boolean showHeads;
    private final Banner header = new Banner();
    private final Banner footer = new Banner();
    private int nameWidth;
    private int scoreWidth;
    private PlayerListOverlays tableOverlays = EMPTY;
    private StringBuilder table = new StringBuilder();
    private Row[] previousRows;
    private int[] pingOffsets;
    private int rulerCount = -1;
    private String rulers;
    private Layout last;

    public PlayerListFrame(FontData.Font font) {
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

    public Layout encode(PlayerListText header, PlayerListText footer, List<Row> rows, boolean rowsChanged, boolean showHeads) {
        boolean headsChanged = this.showHeads != showHeads;
        this.showHeads = showHeads;
        boolean headerChanged = this.header.update(this.font, header);
        boolean footerChanged = this.footer.update(this.font, footer);
        if (this.last != null && !rowsChanged && !headsChanged && !headerChanged && !footerChanged) {
            return this.last;
        }
        int count = rows.size();
        boolean rebuild = this.last == null || headsChanged || (rowsChanged && !this.updatePings(rows));
        if (rebuild) {
            boolean positioned = false;
            for (int i = 0; i < count; i++) {
                Row row = rows.get(i);
                if (row.name.positioned() || row.score.positioned()) {
                    positioned = true;
                    break;
                }
            }
            if (!positioned) {
                this.tableOverlays = EMPTY;
            } else if (this.tableOverlays == EMPTY) {
                this.tableOverlays = new PlayerListOverlays();
            }
        }
        int columns = Math.max(1, Math.ceilDiv(count, COLUMN_ROWS));
        int height = Math.ceilDiv(count, columns);
        PlayerListOverlays topLayers = this.header.reserve(EMPTY);
        PlayerListOverlays overlays = this.tableOverlays;
        if (overlays != EMPTY && (rebuild || !overlays.sameBudget(topLayers))) {
            overlays.resetBudget(topLayers);
            rebuild = true;
        }
        if (rebuild) {
            this.nameWidth = 0;
            this.scoreWidth = 0;
            for (int y = 0; y < height; y++) {
                for (int index = y; index < count; index += height) {
                    Row row = rows.get(index);
                    int name = row.name.positioned() ? overlays.reserve(row.name.lines().getFirst()) : row.nameWidth;
                    int score = row.score.positioned() ? overlays.reserve(row.score.lines().getFirst()) : row.scoreWidth;
                    this.nameWidth = Math.max(this.nameWidth, name);
                    this.scoreWidth = Math.max(this.scoreWidth, score);
                }
            }
        }
        PlayerListOverlays beforeFooter = overlays == EMPTY ? topLayers : overlays;
        PlayerListOverlays bottomLayers = this.footer.reserve(beforeFooter);
        int scoreSpace = this.scoreWidth == 0 ? 0 : (int) Math.ceil(this.font.advance(' ', false));
        int columnWidth = (this.showHeads ? 9 : 0) + this.nameWidth + scoreSpace + this.scoreWidth + 13 + COLUMN_GAP;
        int tableWidth = columns * columnWidth - COLUMN_GAP;
        int totalWidth = Math.max(tableWidth, Math.max(this.header.width, this.footer.width));
        int left = (totalWidth - tableWidth) / 2;
        String top = this.header.centered(this.font, totalWidth, topLayers, 0);
        // 页眉改变但图层预算、起始字节和坐标未变时，整段表格可直接复用。
        if (rebuild || left != this.last.left
                || (overlays != EMPTY && (this.header.lines != this.last.headerLines || !overlays.sameStart(topLayers)))) {
            if (overlays != EMPTY) {
                overlays.resetPlacement(topLayers);
            }
            this.table(
                    rows,
                    columns,
                    height,
                    left,
                    scoreSpace,
                    columnWidth,
                    overlays
            );
        }
        if (bottomLayers != EMPTY) {
            bottomLayers.resetPlacement(beforeFooter);
        }
        String bottom = this.footer.centered(this.font, totalWidth, bottomLayers, this.header.lines + height);
        if (this.rulerCount != count || this.last == null || this.last.left != left
                || this.last.columnWidth != columnWidth || this.last.headerLines != this.header.lines) {
            this.rulers = rulers(count, height, left, columnWidth, this.header.lines);
            this.rulerCount = count;
        }
        int bodyLength = top.length() + this.table.length() + bottom.length();
        StringBuilder text = PlayerListOverlays.begin(this.rulers, bodyLength, topLayers, overlays, bottomLayers);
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
        StringBuilder prefix = new StringBuilder(HEADER_START).append(PREFIX);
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

    private boolean updatePings(List<Row> rows) {
        if (this.rulerCount != rows.size()) {
            return false;
        }
        for (int i = 0; i < rows.size(); i++) {
            Row current = rows.get(i);
            Row previous = this.previousRows[i];
            if (current == previous) {
                continue;
            }
            if (current.name != previous.name || current.score != previous.score
                    || current.nameWidth != previous.nameWidth || current.scoreWidth != previous.scoreWidth) {
                return false;
            }
            // 延迟图标固定占一个字符，保留有无分数对应的图标区间。
            int index = this.pingOffsets[i];
            this.table.setCharAt(index, (char) (this.table.charAt(index) + current.ping - previous.ping));
            this.previousRows[i] = current;
        }
        return true;
    }

    private void table(
            List<Row> rows,
            int columns,
            int height,
            int left,
            int scoreSpace,
            int columnWidth,
            PlayerListOverlays overlays
    ) {
        int count = rows.size();
        if (this.previousRows == null || this.previousRows.length < count) {
            this.previousRows = new Row[Math.max(MAX_PLAYERS, count)];
            this.pingOffsets = new int[this.previousRows.length];
        } else if (this.rulerCount > count) {
            Arrays.fill(this.previousRows, count, this.rulerCount, null);
        }
        if (this.table.capacity() > ContainerTitleCodec.MAX_BYTES) {
            this.table = new StringBuilder(count * 32);
        }
        StringBuilder text = this.table;
        text.setLength(0);
        text.ensureCapacity(count * 32);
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
                int nameWidth = row.name.positioned() ? overlays.nextWidth(row.name.lines().getFirst()) : row.nameWidth;
                String name = cell(row.name, overlays, nameX, line);
                text.append(name).append("§r");
                int scoreWidth = row.score.positioned() ? overlays.nextWidth(row.score.lines().getFirst()) : row.scoreWidth;
                int gap = this.nameWidth - nameWidth + scoreSpace + this.scoreWidth - scoreWidth;
                int scoreX = nameX + nameWidth + gap + 1;
                String score = cell(row.score, overlays, scoreX, line);
                // 被图层替代的正文只保留占位。合并相邻间距，避免单独的 1px 间距被丢弃。
                if (name.isEmpty()) {
                    gap += nameWidth;
                }
                if (scoreWidth > 0) {
                    pad(text, gap + 1 + (score.isEmpty() ? scoreWidth : 0));
                    text.append(score).append("§r").appendCodePoint(PING_FIRST + PING_LEVELS + row.ping);
                } else {
                    pad(text, gap + 2);
                    if (!score.isEmpty()) {
                        text.append(score).append("§r");
                    }
                    text.appendCodePoint(PING_FIRST + row.ping);
                }
                this.previousRows[index] = row;
                this.pingOffsets[index] = text.length() - 1;
                if (x + 1 < columns) {
                    pad(text, COLUMN_GAP);
                }
            }
            text.append('\n');
        }
    }

    private static String cell(PlayerListText value, PlayerListOverlays overlays, int x, int row) {
        if (!value.positioned()) {
            return value.plain();
        }
        return overlays.place(value.lines().getFirst(), x, row);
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

        private PlayerListOverlays reserve(PlayerListOverlays previous) {
            if (!this.raw.positioned()) {
                return EMPTY;
            }
            PlayerListOverlays overlays = new PlayerListOverlays();
            overlays.resetBudget(previous);
            this.width = 0;
            for (PlayerListText.Line line : this.raw.lines()) {
                this.width = Math.max(this.width, overlays.reserve(line));
            }
            return overlays;
        }

        private String centered(FontData.Font font, int width, PlayerListOverlays overlays, int firstRow) {
            if (this.raw.positioned()) {
                this.lines = this.raw.lines().size();
                StringBuilder text = new StringBuilder();
                for (PlayerListText.Line line : this.raw.lines()) {
                    int lineWidth = overlays.nextWidth(line);
                    int x = (width - lineWidth) / 2;
                    String body = overlays.place(line, x == 1 ? 0 : x, firstRow);
                    pad(text, x + (body.isEmpty() ? lineWidth : 0));
                    text.append(body.isEmpty() ? "§r" : body).append('\n');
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
        if (!value.positioned()) {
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
        return boundedWidth(Math.max(widest, line));
    }

    public static int boundedWidth(double width) {
        // 自定义间距可能远超协议范围。先限制行宽，避免居中和列对齐把它展开为巨量占位字符。
        return Math.clamp((long) Math.ceil(width), 0, PlayerListOverlays.POSITION_BIAS);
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
