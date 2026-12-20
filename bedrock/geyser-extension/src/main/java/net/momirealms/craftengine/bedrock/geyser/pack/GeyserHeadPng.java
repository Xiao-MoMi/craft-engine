package net.momirealms.craftengine.bedrock.geyser.pack;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

final class GeyserHeadPng {
    private static final long PNG_SIGNATURE = 0x89504e470d0a1a0aL;
    private static final int IHDR = 0x49484452;
    private static final int IDAT = 0x49444154;
    private static final int IEND = 0x49454e44;
    private static final int PLTE = 0x504c5445;
    private static final int TRNS = 0x74524e53;
    private static final int CHUNK_OVERHEAD = 12;
    private static final byte[] EMPTY = new byte[0];

    private GeyserHeadPng() {
    }

    @Nullable
    static byte[] indexed(int width, int height, int[] pixels) throws IOException {
        Int2IntOpenHashMap indices = new Int2IntOpenHashMap(64);
        indices.defaultReturnValue(-1);
        int[] colors = new int[Math.min(256, pixels.length)];
        int count = 0;
        int transparent = 0;
        for (int color : pixels) {
            if (indices.putIfAbsent(color, count) != -1) {
                continue;
            }
            if (count == 256) {
                return null;
            }
            colors[count++] = color;
            if ((color >>> 24) != 255) {
                transparent++;
            }
        }

        // 有透明度的颜色放在前面，tRNS 只写这部分，其余颜色保持首次出现的顺序。
        byte[] rgb = new byte[count * 3];
        byte[] alpha = new byte[transparent];
        int nextAlpha = 0;
        int nextOpaque = transparent;
        for (int i = 0; i < count; i++) {
            int color = colors[i];
            int index = (color >>> 24) == 255 ? nextOpaque++ : nextAlpha++;
            if (index != i) {
                indices.put(color, index);
            }
            rgb[3 * index] = (byte) (color >>> 16);
            rgb[3 * index + 1] = (byte) (color >>> 8);
            rgb[3 * index + 2] = (byte) color;
            if (index < transparent) {
                alpha[index] = (byte) (color >>> 24);
            }
        }

        int bits = bitDepth(count);
        byte[] compressed = compress(width, height, pixels, indices, bits);
        ByteBuffer header = ByteBuffer.allocate(13);
        header.putInt(width).putInt(height).put((byte) bits).put((byte) 3);
        return assemble(header.array(), rgb, alpha, compressed);
    }

    private static int bitDepth(int count) {
        if (count <= 2) {
            return 1;
        }
        if (count <= 4) {
            return 2;
        }
        return count <= 16 ? 4 : 8;
    }

    private static byte[] compress(int width, int height, int[] pixels, Int2IntOpenHashMap indices, int bits) throws IOException {
        int stride = 1 + (width * bits + 7) / 8;
        byte[] rows = new byte[stride * height];
        int pixel = 0;
        for (int y = 0; y < height; y++) {
            // 每行首字节保留为 0（无过滤），颜色索引从高位开始装入。
            int start = y * stride + 1;
            for (int bit = 0; bit < width * bits; bit += bits) {
                int index = indices.get(pixels[pixel++]);
                rows[start + bit / 8] |= (byte) (index << (8 - bits - bit % 8));
            }
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(Math.min(rows.length, 1024));
        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
        try (DeflaterOutputStream stream = new DeflaterOutputStream(bytes, deflater)) {
            stream.write(rows);
        } finally {
            deflater.end();
        }
        return bytes.toByteArray();
    }

    private static byte[] assemble(byte[] header, byte[] rgb, byte[] alpha, byte[] compressed) {
        int chunks = alpha.length == 0 ? 4 : 5;
        int size = Long.BYTES + CHUNK_OVERHEAD * chunks + header.length + rgb.length + alpha.length + compressed.length;
        ByteBuffer png = ByteBuffer.allocate(size);
        CRC32 crc = new CRC32();
        png.putLong(PNG_SIGNATURE);
        chunk(png, crc, IHDR, header);
        chunk(png, crc, PLTE, rgb);
        if (alpha.length > 0) {
            chunk(png, crc, TRNS, alpha);
        }
        chunk(png, crc, IDAT, compressed);
        chunk(png, crc, IEND, EMPTY);
        return png.array();
    }

    private static void chunk(ByteBuffer png, CRC32 crc, int type, byte[] data) {
        png.putInt(data.length);
        int start = png.position();
        png.putInt(type).put(data);
        crc.reset();
        crc.update(png.array(), start, Integer.BYTES + data.length);
        png.putInt((int) crc.getValue());
    }

    static boolean validSkull(byte[] png) {
        ByteBuffer data = ByteBuffer.wrap(png);
        if (png.length < 33 || data.getLong(0) != PNG_SIGNATURE || data.getInt(8) != 13 || data.getInt(12) != IHDR || data.getInt(16) != 48 || data.getInt(20) != 16) {
            return false;
        }
        CRC32 crc = new CRC32();
        boolean pixels = false;
        for (int offset = 8; offset <= png.length - 12;) {
            int length = data.getInt(offset);
            if (length < 0 || length > png.length - offset - 12) {
                return false;
            }
            crc.reset();
            crc.update(png, offset + 4, length + 4);
            if ((int) crc.getValue() != data.getInt(offset + 8 + length)) {
                return false;
            }
            int type = data.getInt(offset + 4);
            offset += length + 12;
            if (type == IEND) {
                return pixels && length == 0 && offset == png.length;
            }
            pixels |= type == IDAT && length > 0;
        }
        return false;
    }
}
