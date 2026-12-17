package net.momirealms.craftengine.bedrock.text;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

public final class BetterHudFrame {
    public static final String PREFIX = "ce:bh/";
    public static final int PREFIX_BYTES = PREFIX.length() + 16;
    public static final int MAX_SLOTS = 256;
    public static final int MAX_DYNAMIC_SLOTS = 1024;
    public static final int MAX_BYTES = 30000;
    public static final int SLOT_BYTES = 20;
    public static final int BIAS = 5000;
    private final StringBuilder buffer;
    private final String empty;
    private final int slotsStart;
    private int length;
    private boolean visible;

    public BetterHudFrame(String prefix, int slots) {
        if (!validPrefix(prefix) || slots < 1 || slots > MAX_SLOTS) {
            throw new IllegalArgumentException("Invalid BetterHud layout");
        }
        this.slotsStart = PREFIX_BYTES;
        this.empty = prefix + "0".repeat(slots * SLOT_BYTES);
        this.buffer = new StringBuilder(this.empty);
        this.length = this.empty.length();
    }

    public BetterHudFrame(String prefix, BetterHudMapping mapping) {
        if (!validPrefix(prefix)) {
            throw new IllegalArgumentException("Invalid BetterHud prefix");
        }
        this.slotsStart = PREFIX_BYTES + mapping.groups().size() * BetterHudMapping.GROUP_BYTES;
        this.empty = prefix + "0".repeat(this.slotsStart - PREFIX_BYTES);
        this.buffer = new StringBuilder(this.empty);
    }

    public void beginGroups(int[] counts, int[] indices) {
        this.clear();
        int slots = 0;
        for (int i = 0; i < counts.length; i++) {
            int offset = PREFIX_BYTES + i * BetterHudMapping.GROUP_BYTES;
            indices[i] = slots;
            this.number(offset, slots, 4);
            this.number(offset + 4, counts[i], 4);
            slots += counts[i];
        }
        if (slots > MAX_DYNAMIC_SLOTS) {
            throw new IllegalArgumentException("Too many BetterHud instances");
        }
        this.length += slots * SLOT_BYTES;
        this.buffer.append(EmptySlots.ZEROS, 0, slots * SLOT_BYTES);
    }

    private static final class EmptySlots {
        private static final String ZEROS = "0".repeat(MAX_DYNAMIC_SLOTS * SLOT_BYTES);
    }

    public void clear() {
        this.buffer.setLength(0);
        this.buffer.append(this.empty);
        this.length = this.empty.length();
        this.visible = false;
    }

    public static boolean validImageSize(int width, int height) {
        return width > 0 && height > 0 && width <= 9999 && height <= 9999;
    }

    public void image(
            int slot,
            int x,
            int y,
            int width,
            int height,
            int texture
    ) {
        if (!validImageSize(width, height) || texture < 0 || texture > 9999) {
            return;
        }
        int offset = this.place(slot, x, y);
        this.number(offset + 8, width, 4);
        this.number(offset + 12, height, 4);
        this.number(offset + 16, texture, 4);
    }

    public void images(int firstSlot, BetterHudFrame cached) {
        int start = PREFIX_BYTES + firstSlot * SLOT_BYTES;
        int size = cached.empty.length() - PREFIX_BYTES;
        if (start < PREFIX_BYTES || start + size > this.empty.length()) {
            throw new IndexOutOfBoundsException(firstSlot);
        }
        for (int i = 0; i < size; i++) {
            this.buffer.setCharAt(start + i, cached.buffer.charAt(PREFIX_BYTES + i));
        }
        this.visible |= cached.visible;
    }

    public int remainingBytes() {
        return MAX_BYTES - this.length;
    }

    public void text(int slot, int x, int y, String text, int utf8Bytes) {
        // 两种模式在排版时都已计算过 UTF-8 长度。JSON UI 使用绝对字节位置截取文字。
        if (utf8Bytes == 0 || utf8Bytes > this.remainingBytes()) {
            return;
        }
        int end = this.length + utf8Bytes;
        int offset = this.place(slot, x, y);
        this.number(offset + 8, this.length, 5);
        this.number(offset + 13, end, 5);
        this.buffer.append(text);
        this.length = end;
    }

    private int place(int slot, int x, int y) {
        int offset = this.slotsStart + slot * SLOT_BYTES;
        this.number(offset, Math.clamp(x, 1 - BIAS, BIAS - 1) + BIAS, 4);
        this.number(offset + 4, Math.clamp(y, 1 - BIAS, BIAS - 1) + BIAS, 4);
        this.visible = true;
        return offset;
    }

    private void number(int offset, int value, int digits) {
        for (int i = offset + digits - 1; i >= offset; i--) {
            this.buffer.setCharAt(i, (char) ('0' + value % 10));
            value /= 10;
        }
    }

    public boolean matches(String previous) {
        return this.visible ? previous.contentEquals(this.buffer) : previous.isEmpty();
    }

    public String encode() {
        return this.visible ? this.buffer.toString() : "";
    }

    public static String read(ByteBuffer buffer) {
        if (!buffer.hasRemaining()) {
            return "";
        }
        if ((buffer.remaining() != PREFIX_BYTES && buffer.remaining() < PREFIX_BYTES + SLOT_BYTES) || buffer.remaining() > MAX_BYTES) {
            throw new IllegalArgumentException("Invalid BetterHud frame length");
        }
        String frame;
        if (buffer.hasArray()) {
            frame = new String(buffer.array(), buffer.arrayOffset() + buffer.position(), buffer.remaining(), StandardCharsets.UTF_8);
            buffer.position(buffer.limit());
        } else {
            frame = StandardCharsets.UTF_8.decode(buffer).toString();
        }
        if ((frame.length() != PREFIX_BYTES && frame.length() < PREFIX_BYTES + SLOT_BYTES) || !hasPrefix(frame)) {
            throw new IllegalArgumentException("Invalid BetterHud frame");
        }
        return frame;
    }

    public static boolean validPrefix(String prefix) {
        return prefix.length() == PREFIX_BYTES && hasPrefix(prefix);
    }

    private static boolean hasPrefix(String frame) {
        if (!frame.startsWith(PREFIX)) {
            return false;
        }
        for (int i = PREFIX.length(); i < PREFIX_BYTES; i++) {
            char value = frame.charAt(i);
            if ((value < '0' || value > '9') && (value < 'a' || value > 'f')) {
                return false;
            }
        }
        return true;
    }
}
