package net.momirealms.craftengine.bedrock.text;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

public final class ContainerTitleCodec {
    public static final String MENU_MARKER = "ce:layout/";
    public static final String NATIVE_MENU_MARKER = MENU_MARKER + "native/";
    public static final int MAX_CHEST_ROWS = 6;
    public static final String TITLE_MARKER = "ce:title/";
    public static final String ACTIONBAR_MARKER = "ce:action/";
    public static final String POSITION_MARKER = "§r~p";
    public static final String UNICODE_MARKER = "§r~u";
    public static final String SHADOW_OVERRIDE_MARKER = "§r~q";
    public static final String UNICODE_SHADOW_OVERRIDE_MARKER = "§r~v";
    public static final String IMAGE_MARKER = "§r~i";
    public static final int POSITION_MARKER_BYTES = 5;
    public static final int X_BYTES = 6;
    public static final int X_BIAS = 500000;
    public static final int Y_BYTES = 11;
    public static final String FORMAT_PREFIX = "%.";
    public static final int FORMAT_BYTES = 7;
    public static final int ENTRY_BYTES = FORMAT_BYTES * 2;
    public static final char COUNT_PREFIX = 'N';
    public static final char COUNT_SUFFIX = ':';
    public static final int COUNT_BYTES = 6;
    public static final int MAX_BYTES = 9999;
    public static final int MAX_LAYERS = MAX_BYTES / ENTRY_BYTES;
    private static final String[] CHEST_MARKERS = new String[MAX_CHEST_ROWS];

    static {
        for (int rows = 1; rows <= MAX_CHEST_ROWS; rows++) {
            CHEST_MARKERS[rows - 1] = MENU_MARKER + rows + "/";
        }
    }

    private ContainerTitleCodec() {
    }

    public static String chestMarker(int rows) {
        return CHEST_MARKERS[rows - 1];
    }

    public static String positioned(String marker, ContainerTitleLayout.MeasuredLayout layout, boolean centered, Function<List<ContainerTitleLayout.Run>, String> serialize) {
        return positioned(marker, layout, centered, 1, serialize);
    }

    public static String positioned(String marker, ContainerTitleLayout.MeasuredLayout layout, boolean centered, int imageScale, Function<List<ContainerTitleLayout.Run>, String> serialize) {
        return encode(marker, positionedLayers(layout, centered, imageScale, serialize));
    }

    public static List<String> positionedLayers(ContainerTitleLayout.MeasuredLayout layout, boolean centered, Function<List<ContainerTitleLayout.Run>, String> serialize) {
        return positionedLayers(layout, centered, 1, serialize);
    }

    private static List<String> positionedLayers(ContainerTitleLayout.MeasuredLayout layout, boolean centered, int imageScale, Function<List<ContainerTitleLayout.Run>, String> serialize) {
        List<String> result = new ArrayList<>(layout.layers().size());
        StringBuilder line = new StringBuilder(48);
        for (int i = 0; i < layout.layers().size(); i++) {
            List<ContainerTitleLayout.Run> runs = layout.layers().get(i);
            if (runs.isEmpty()) {
                result.add("");
                continue;
            }
            long x = X_BIAS + (long) layout.halfLeft()[i] - (centered ? layout.width() : 0);
            if (x < 0 || x >= 1000000) {
                throw new UnsupportedOperationException("Layer exceeds horizontal coordinate range");
            }
            int y = layout.baselines() == null ? 0 : layout.baselines()[i];
            boolean image = runs.getFirst().image();
            line.setLength(0);
            appendPosition(line, layerMarker(layout, i), (int) x, y);
            if (image) {
                GuiGlyphImage.append(line, runs.getFirst().text(), imageScale);
            } else {
                line.append(serialize.apply(runs));
            }
            result.add(line.toString());
        }
        return result;
    }

    static String layerMarker(ContainerTitleLayout.MeasuredLayout layout, int index) {
        if (layout.layers().get(index).getFirst().image()) {
            return IMAGE_MARKER;
        }
        if (layout.shadowOverride(index)) {
            return layout.unicode(index) ? UNICODE_SHADOW_OVERRIDE_MARKER : SHADOW_OVERRIDE_MARKER;
        }
        return layout.unicode(index) ? UNICODE_MARKER : POSITION_MARKER;
    }

    static void appendPosition(StringBuilder out, String marker, int biasedX, long baseline) {
        out.append(marker);
        appendNumber(out, biasedX, 100000);
        if (baseline == 0) {
            out.append("+0000000000");
            return;
        }
        out.append(baseline < 0 ? '-' : '+');
        long magnitude = Math.abs(baseline);
        for (int divisor = 1000000000; divisor > 0; divisor /= 10) {
            out.append((char) ('0' + magnitude / divisor % 10));
        }
    }

    public static String encode(String marker, List<String> layers) {
        return encode(marker, layers, layers.size());
    }

    static String encode(String marker, List<String> layers, int visibleEntries) {
        if (layers.size() > MAX_LAYERS) {
            throw new UnsupportedOperationException("Title table exceeds protocol capacity");
        }
        StringBuilder countBuilder = new StringBuilder(COUNT_BYTES).append(COUNT_PREFIX);
        appendNumber(countBuilder, visibleEntries);
        String count = countBuilder.append(COUNT_SUFFIX).toString();
        int headerBytes = ENTRY_BYTES * layers.size();
        // 索引表是 ASCII，每层两个 %.0000s 分别记录正文的 UTF-8 字节偏移和长度。
        int payloadStart = marker.length() + count.length();
        StringBuilder payload = new StringBuilder(payloadStart + headerBytes).append(marker).append(count);
        int byteOffset = headerBytes;
        int characterCount = payloadStart + headerBytes;
        for (String layer : layers) {
            // 重置前缀让纯数字文本在客户端表达式中仍按字符串处理。
            if (!layer.isEmpty() && !layer.startsWith("§r")) {
                throw new UnsupportedOperationException("Title layer has no formatting prefix");
            }
            if (layer.contains(marker) || layer.contains(count)) {
                throw new UnsupportedOperationException("Title contains its layout marker or layer count");
            }
            int byteLength = utf8Length(layer, 0);
            if (byteOffset + byteLength > MAX_BYTES) {
                throw new UnsupportedOperationException("Title exceeds the four-digit layout table");
            }
            appendFormat(payload, byteOffset);
            appendFormat(payload, byteLength);
            byteOffset += byteLength;
            characterCount += layer.length();
        }
        // 复用索引表的缓冲区追加正文，按 UTF-16 字符数预留容量，避免按字节数过量分配。
        payload.ensureCapacity(characterCount);
        for (String layer : layers) {
            payload.append(layer);
        }
        String encoded = payload.toString();
        verifySlices(encoded, payloadStart, layers, marker.startsWith(MENU_MARKER));
        return encoded;
    }

    public static int utf8Length(CharSequence layer, int start) {
        // 只统计长度，不创建 UTF-8 字节数组；孤立代理字符按 Java 编码器的 '?' 替换计一字节。
        int bytes = 0;
        for (int i = start, length = layer.length(); i < length; i++) {
            char character = layer.charAt(i);
            if (character < 0x80) {
                bytes++;
            } else if (character < 0x800) {
                bytes += 2;
            } else if (!Character.isSurrogate(character)) {
                bytes += 3;
            } else if (Character.isHighSurrogate(character) && i + 1 < length && Character.isLowSurrogate(layer.charAt(i + 1))) {
                bytes += 4;
                i++;
            } else {
                bytes++;
            }
        }
        return bytes;
    }

    private static void appendFormat(StringBuilder output, int value) {
        output.append(FORMAT_PREFIX);
        appendNumber(output, value);
        output.append('s');
    }

    static void appendNumber(StringBuilder output, int value) {
        appendNumber(output, value, 1000);
    }

    static void appendNumber(StringBuilder output, int value, int divisor) {
        for (; divisor > 0; divisor /= 10) {
            output.append((char) ('0' + value / divisor % 10));
        }
    }

    private static void verifySlices(String payload, int payloadStart, List<String> layers, boolean anchoredEntries) {
        // 这里模拟 Java 字符串操作，位置使用 UTF-16 下标，不是索引表中的 UTF-8 字节偏移。
        int characterOffset = payloadStart + ENTRY_BYTES * layers.size();
        // 容器的索引字段已锚定。正文不含索引表的起始串时，减去前缀不可能再删掉正文。
        if (anchoredEntries && payload.indexOf(FORMAT_PREFIX, characterOffset) < 0) {
            return;
        }
        for (int i = 0; i < layers.size(); i++) {
            // 容器 UI 用 ^ 锚定索引字段，只会删除一次前缀。正文和计分板仍需检查重复匹配。
            if (!anchoredEntries) {
                int entry = payloadStart + i * ENTRY_BYTES;
                int lengthEntry = entry + FORMAT_BYTES;
                if (!startsWithAfterRemovingPrefix(payload, payloadStart, entry, payload, entry, FORMAT_BYTES)
                        || !startsWithAfterRemovingPrefix(payload, payloadStart, lengthEntry, payload, lengthEntry, FORMAT_BYTES)) {
                    throw new UnsupportedOperationException("Title layout table conflicts with its contents");
                }
            }
            String expected = layers.get(i);
            if (!startsWithAfterRemovingPrefix(payload, payloadStart, characterOffset, expected, 0, expected.length())) {
                throw new UnsupportedOperationException("Title layer conflicts with its prefix");
            }
            characterOffset += expected.length();
        }
    }

    @SuppressWarnings("BooleanMethodIsAlwaysInverted")
    private static boolean startsWithAfterRemovingPrefix(String source, int payloadStart, int position, String expected, int expectedOffset, int expectedLength) {
        // 首次匹配必定在开头；后续按非重叠匹配跳过，与 String.replace 的语义一致。
        int prefixLength = position - payloadStart;
        int matched = 0;
        while (matched < expectedLength) {
            if (position >= source.length()) {
                return false;
            }
            if (prefixLength > 0 && source.regionMatches(position, source, payloadStart, prefixLength)) {
                position += prefixLength;
                continue;
            }
            if (source.charAt(position) != expected.charAt(expectedOffset + matched)) {
                return false;
            }
            position++;
            matched++;
        }
        return true;
    }
}
