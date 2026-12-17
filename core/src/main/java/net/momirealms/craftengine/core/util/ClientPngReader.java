package net.momirealms.craftengine.core.util;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.zip.Adler32;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

public final class ClientPngReader {
    private static final long SIGNATURE = 0x89504e470d0a1a0aL;
    private static final int IHDR = 0x49484452;
    private static final int IDAT = 0x49444154;
    private static final int IEND = 0x49454e44;

    private ClientPngReader() {
    }

    public static BufferedImage read(InputStream input) throws IOException {
        byte[] png = input.readAllBytes();
        BufferedImage image;
        try {
            image = PngOptimizer.readPng(new ByteArrayInputStream(png));
        } catch (IOException exception) {
            restoreChecksums(png);
            image = PngOptimizer.readPng(new ByteArrayInputStream(png));
        }
        if (image != null && PngOptimizer.isRawGrayscale(image)) {
            // Preserve PNG gray samples before getRGB()/Graphics2D applies linear-gray conversion.
            BufferedImage result = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
            int[] pixels = ((DataBufferInt) result.getRaster().getDataBuffer()).getData();
            PngOptimizer.readPixels(image, pixels, 0, image.getWidth());
            return result;
        }
        return image;
    }

    public static void validateStructure(byte[] png) throws IOException {
        ByteBuffer buffer = pngBuffer(png);
        if (chunkLength(buffer, 8) != 13 || buffer.getInt(12) != IHDR || buffer.getInt(16) <= 0 || buffer.getInt(20) <= 0) {
            throw new IOException("Invalid PNG header");
        }
        // 直拷时只检查数据块边界，保留保护过的 CRC 和 Adler 校验值。
        int dataLength = 0;
        for (int offset = 33; offset < png.length;) {
            int length = chunkLength(buffer, offset);
            int type = buffer.getInt(offset + 4);
            if (type == IDAT) {
                dataLength += length;
            } else if (type == IEND) {
                if (length != 0 || dataLength < 6) {
                    throw new IOException("Incomplete PNG data");
                }
                return;
            }
            offset += length + 12;
        }
        throw new IOException("Missing PNG end chunk");
    }

    private static ByteBuffer pngBuffer(byte[] png) throws IOException {
        ByteBuffer buffer = ByteBuffer.wrap(png);
        if (png.length < 8 || buffer.getLong(0) != SIGNATURE) {
            throw new IOException("Invalid PNG signature");
        }
        return buffer;
    }

    private static void restoreChecksums(byte[] png) throws IOException {
        ByteBuffer buffer = pngBuffer(png);
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        for (int offset = 8; offset < png.length;) {
            int length = chunkLength(buffer, offset);
            if (buffer.getInt(offset + 4) == IDAT) {
                compressed.write(png, offset + 8, length);
            }
            offset += length + 12;
        }
        byte[] data = compressed.toByteArray();
        if (data.length < 6) {
            throw new IOException("Missing PNG zlib stream");
        }
        Adler32 adler = new Adler32();
        Inflater inflater = new Inflater(true);
        try {
            inflater.setInput(data, 2, data.length - 6);
            byte[] scanlines = new byte[8192];
            while (!inflater.finished()) {
                int count = inflater.inflate(scanlines);
                if (count == 0 && !inflater.finished()) {
                    throw new IOException("Incomplete PNG deflate stream");
                }
                adler.update(scanlines, 0, count);
            }
        } catch (DataFormatException exception) {
            throw new IOException("Invalid PNG deflate stream", exception);
        } finally {
            inflater.end();
        }
        int checksum = (int) adler.getValue();
        int compressedOffset = 0;
        CRC32 crc = new CRC32();
        for (int offset = 8; offset < png.length;) {
            int length = chunkLength(buffer, offset);
            if (buffer.getInt(offset + 4) == IDAT) {
                for (int index = Math.max(0, data.length - 4 - compressedOffset); index < length; index++) {
                    int trailerIndex = compressedOffset + index - (data.length - 4);
                    png[offset + 8 + index] = (byte) (checksum >>> ((3 - trailerIndex) * 8));
                }
                compressedOffset += length;
            }
            crc.reset();
            crc.update(png, offset + 4, length + 4);
            buffer.putInt(offset + 8 + length, (int) crc.getValue());
            offset += length + 12;
        }
    }

    private static int chunkLength(ByteBuffer buffer, int offset) throws IOException {
        if (buffer.limit() - offset < 12) {
            throw new IOException("Truncated PNG chunk");
        }
        int length = buffer.getInt(offset);
        if (length < 0 || length > buffer.limit() - offset - 12) {
            throw new IOException("Invalid PNG chunk length");
        }
        return length;
    }
}
