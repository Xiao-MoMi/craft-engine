package net.momirealms.craftengine.core.util;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntArrays;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.util.zopfli.Options;
import net.momirealms.craftengine.core.util.zopfli.ZopfliOutputStream;
import org.jetbrains.annotations.Nullable;
import org.w3c.dom.Node;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.Rectangle;
import java.awt.color.ColorSpace;
import java.awt.image.*;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

public final class PngOptimizer {
    private static final byte[] PNG_SIGNATURE = new byte[] { (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n' };
    private static final byte[] IDAT = "IDAT".getBytes(StandardCharsets.UTF_8);
    private static final byte[] IEND = "IEND".getBytes(StandardCharsets.UTF_8);
    private static final byte[] tRNS = "tRNS".getBytes(StandardCharsets.UTF_8);
    private static final byte[] PLTE = "PLTE".getBytes(StandardCharsets.UTF_8);
    private static final byte[] IHDR = "IHDR".getBytes(StandardCharsets.UTF_8);

    private final BufferedImage src;
    private final int zopfliIterations;

    public PngOptimizer(BufferedImage src) {
        this(src, Config.optimizeTexture() ? Config.zopfliIterations() : 0);
    }

    public PngOptimizer(BufferedImage src, int zopfliIterations) {
        this.src = src;
        this.zopfliIterations = zopfliIterations;
    }

    @Nullable
    public static BufferedImage readPng(InputStream input) throws IOException {
        return readPng(input, null);
    }

    @Nullable
    public static BufferedImage readPng(InputStream input, @Nullable Rectangle region) throws IOException {
        // Pack images are already in memory; avoid ImageIO's temporary-file cache.
        try (ImageInputStream stream = new MemoryCacheImageInputStream(input)) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                return null;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(stream, true, false);
                ImageReadParam params = null;
                if (region != null) {
                    params = reader.getDefaultReadParam();
                    params.setSourceRegion(region);
                }
                BufferedImage image = reader.read(0, params);
                if (isRawGrayscale(image) && image.getColorModel().hasAlpha()) {
                    restorePackedGrayTransparency(image, reader.getImageMetadata(0));
                }
                return image;
            } finally {
                reader.dispose();
            }
        }
    }

    private static void restorePackedGrayTransparency(BufferedImage image, IIOMetadata metadata) {
        String format = "javax_imageio_png_1.0";
        if (!format.equals(metadata.getNativeMetadataFormatName())) return;
        Node root = metadata.getAsTree(format);
        Node header = child(root, "IHDR");
        Node transparency = child(root, "tRNS");
        if (header == null || transparency == null) return;
        Node gray = child(transparency, "tRNS_Grayscale");
        if (gray == null) return;
        int bits = Integer.parseInt(header.getAttributes().getNamedItem("bitDepth").getNodeValue());
        if (bits >= 8) return;

        // ImageIO expands packed gray samples to 8 bits, but compares tRNS against
        // the unscaled key. Rebuild alpha using the key in the expanded range.
        int key = Integer.parseInt(gray.getAttributes().getNamedItem("gray").getNodeValue());
        int expandedKey = key * 255 / ((1 << bits) - 1);
        var raster = image.getRaster();
        int[] grayRow = new int[image.getWidth()];
        int[] alphaRow = new int[image.getWidth()];
        for (int y = 0; y < image.getHeight(); y++) {
            raster.getSamples(0, y, image.getWidth(), 1, 0, grayRow);
            for (int x = 0; x < image.getWidth(); x++) {
                alphaRow[x] = grayRow[x] == expandedKey ? 0 : 255;
            }
            raster.setSamples(0, y, image.getWidth(), 1, 1, alphaRow);
        }
    }

    private static Node child(Node parent, String name) {
        for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (name.equals(node.getNodeName())) return node;
        }
        return null;
    }

    public void write(OutputStream os) throws IOException {
        write(os, this.src.getWidth(), this.src.getHeight(), readPixels(this.src), this.zopfliIterations);
    }

    public static void writeArgb(OutputStream output, int width, int height, int[] pixels) throws IOException {
        validateArgb(width, height, pixels);
        write(output, width, height, pixels, 0);
    }

    private static void validateArgb(int width, int height, int[] pixels) {
        if (width <= 0 || height <= 0 || pixels.length != Math.multiplyExact(width, height)) {
            throw new IllegalArgumentException("ARGB pixel count does not match image dimensions");
        }
    }

    public static void writeArgbPrefix(OutputStream output, int width, int height, int[] pixels) throws IOException {
        if (width <= 0 || height <= 0 || pixels.length > Math.multiplyExact(width, height) || pixels.length % width != 0) {
            throw new IllegalArgumentException("ARGB prefix must consist of complete rows within the image");
        }
        write(output, width, height, pixels, 0);
    }

    private static void write(OutputStream os, int width, int height, int[] pixels, int zopfli) throws IOException {
        RowCompressor compressor = zopfli > 0
                ? (rows, rowBytes, encoder) -> compressImageZopfli(rows, rowBytes, encoder, zopfli)
                : PngOptimizer::compressImageStandard;
        write(os, width, height, pixels, compressor);
    }

    private static void write(OutputStream os, int width, int height, int[] pixels, RowCompressor compressor) throws IOException {
        ImageColorInfo info = createColorInfo(pixels, width * height - pixels.length);
        ImageData bestChoice = findBestFileStructure(width, height, info, compressor);
        {
            os.write(PNG_SIGNATURE);
        }
        {
            final byte compressionMethod = 0;
            final byte filterMethod = 0;
            final InterlaceMethod interlaceMethod = InterlaceMethod.NONE;
            final ImageHeader imageHeader = new ImageHeader(width, height, bestChoice.bitDepth, bestChoice.colorType, compressionMethod, filterMethod, interlaceMethod);
            writeChunkIHDR(os, imageHeader);
        }

        os.write(bestChoice.data);
        writeChunkIEND(os);
        os.close();
    }

    private static ImageColorInfo createColorInfo(int[] pixels, int trailingPixels) {
        Int2IntOpenHashMap ope = new Int2IntOpenHashMap();
        Int2IntOpenHashMap tra = new Int2IntOpenHashMap();
        boolean hasAlpha = false;
        boolean hasPalette = true;

        for (int argb : pixels) {
            int alpha = (argb >> 24) & 0xFF;
            hasAlpha |= alpha != 255;
            if (!hasPalette) continue;
            if (alpha == 255) {
                ope.addTo(argb, 1);
            } else {
                tra.addTo(argb, 1);
            }
            if (ope.size() + tra.size() > 256) {
                // More than 256 colors cannot be represented by a PNG palette.
                hasPalette = false;
                ope.clear();
                tra.clear();
            }
        }

        // Add the implicit zeros last so equal-frequency colors keep their original traversal order.
        if (trailingPixels > 0) {
            hasAlpha = true;
            if (hasPalette) {
                tra.addTo(0, trailingPixels);
                hasPalette = ope.size() + tra.size() <= 256;
            }
        }
        return new ImageColorInfo(pixels, ope, tra, hasAlpha, hasPalette);
    }

    /** Supports standard ImageIO image types and non-premultiplied 8/16-bit grayscale PNGs. */
    public static boolean canOptimize(BufferedImage image) {
        return image.getType() != BufferedImage.TYPE_CUSTOM || isRawGrayscale(image);
    }

    static boolean isRawGrayscale(BufferedImage image) {
        ColorModel model = image.getColorModel();
        if (!(model instanceof ComponentColorModel) || model.getColorSpace().getType() != ColorSpace.TYPE_GRAY || model.isAlphaPremultiplied()) {
            return false;
        }
        int bits = model.getComponentSize(0);
        return ((model.getTransferType() == DataBuffer.TYPE_BYTE && bits == 8)
                || (model.getTransferType() == DataBuffer.TYPE_USHORT && bits == 16))
                && (!model.hasAlpha() || model.getComponentSize(1) == bits);
    }

    public static int[] readPixels(BufferedImage image) {
        int width = image.getWidth();
        int[] pixels = new int[Math.multiplyExact(width, image.getHeight())];
        readPixels(image, pixels, 0, width);
        return pixels;
    }

    public static void readPixels(BufferedImage image, int[] pixels, int offset, int scanlineStride) {
        int width = image.getWidth();
        int height = image.getHeight();
        if (image.getType() == BufferedImage.TYPE_INT_ARGB && offset == 0 && scanlineStride == width) {
            image.getRaster().getDataElements(0, 0, width, height, pixels);
            return;
        }
        if (!isRawGrayscale(image)) {
            image.getRGB(0, 0, width, height, pixels, offset, scanlineStride);
            return;
        }

        // ImageIO labels PNG gray samples as linear CS_GRAY. getRGB()/Graphics2D can
        // therefore change their brightness; texture decoding must preserve the samples.
        Raster raster = image.getRaster();
        boolean hasAlpha = image.getColorModel().hasAlpha();
        int shift = image.getColorModel().getComponentSize(0) - 8;
        int[] grayRow = new int[width];
        int[] alphaRow = hasAlpha ? new int[width] : null;
        for (int y = 0; y < height; y++) {
            raster.getSamples(0, y, width, 1, 0, grayRow);
            if (hasAlpha) {
                raster.getSamples(0, y, width, 1, 1, alphaRow);
            }
            for (int x = 0; x < width; x++) {
                // Match STB's 16-to-8 conversion by retaining the high byte.
                int gray = grayRow[x] >>> shift;
                int alpha = hasAlpha ? alphaRow[x] >>> shift : 255;
                pixels[offset++] = (alpha << 24) | (gray << 16) | (gray << 8) | gray;
            }
            offset += scanlineStride - width;
        }
    }

    private static ImageData findBestFileStructure(int width, int height, ImageColorInfo info, RowCompressor compressor) throws IOException {
        int channels = info.hasAlpha() ? 4 : 3;
        int rowBytes = Math.addExact(1, Math.multiplyExact(width, channels));
        RowEncoder encoder = (row, rows, data) -> writeNormalRows(
                info.pixels(),
                row * width,
                width,
                rows,
                info.hasAlpha(),
                data
        );
        byte[] normalSize = compressRows(
                width,
                height,
                info.pixels().length,
                rowBytes,
                null,
                compressor,
                encoder
        );
        // 可以考虑使用调色盘
        if (info.hasPalette()) {
            Pair<Palette, byte[]> palettePair = tryPalette(width, height, info, compressor);
            byte[] paletteSize = palettePair.right();
            if (normalSize.length > paletteSize.length) {
                return new ImageData(PngColorType.INDEXED_COLOR, (byte) palettePair.left().calculateBitDepth(), paletteSize);
            }
        }
        // RGB(A) and palette PNGs keep the same interpretation in ImageIO and STB.
        // Single-channel PNGs would reintroduce ImageIO's linear-gray conversion.
        return new ImageData(info.hasAlpha() ? PngColorType.TRUE_COLOR_WITH_ALPHA : PngColorType.TRUE_COLOR, (byte) 8, normalSize);
    }

    private static byte[] compressRows(
            int width,
            int height,
            int pixelCount,
            int rowBytes,
            @Nullable Palette palette,
            RowCompressor compressor,
            RowEncoder encoder
    ) throws IOException {
        if (pixelCount < width * height) {
            encoder = padTransparentRows(encoder, pixelCount / width, width, rowBytes, palette);
        }
        return compressor.compress(height, rowBytes, encoder);
    }

    private static RowEncoder padTransparentRows(RowEncoder encoder, int usedRows, int width, int rowBytes, @Nullable Palette palette) {
        byte[] transparentRow = new byte[rowBytes];
        // ARGB zero may have a nonzero palette index. Reuse the normal packing rules for the final partial byte.
        if (palette != null && palette.getPaletteIndex(0) != 0) {
            writePaletteRows(new int[width], 0, width, 1, rowBytes, palette.calculateBitDepth(), palette, transparentRow);
        }
        return (row, rows, data) -> {
            int present = Math.clamp(usedRows - row, 0, rows);
            if (present > 0) {
                encoder.encode(row, present, data);
            }
            for (int y = present; y < rows; y++) {
                System.arraycopy(transparentRow, 0, data, y * rowBytes, rowBytes);
            }
        };
    }

    private static void writeNormalRows(int[] pixels, int sourceIndex, int width, int rows, boolean hasAlpha, byte[] data) {
        int offset = 0;
        for (int y = 0; y < rows; y++) {
            data[offset++] = (byte) FilterType.NONE.ordinal();
            for (int x = 0; x < width; x++) {
                final int argb = pixels[sourceIndex++];
                final int alpha = 0xff & argb >> 24;
                final int red = 0xff & argb >> 16;
                final int green = 0xff & argb >> 8;
                final int blue = 0xff & argb >> 0;
                data[offset++] = (byte) red;
                data[offset++] = (byte) green;
                data[offset++] = (byte) blue;
                if (hasAlpha) {
                    data[offset++] = (byte) alpha;
                }
            }
        }
    }

    private static Pair<Palette, byte[]> tryPalette(int width, int height, ImageColorInfo info, RowCompressor compressor) throws IOException {
        ByteArrayOutputStream paletteOs = new ByteArrayOutputStream();
        Palette palette;
        if (info.hasAlpha()) {
            palette = new ExactTransparentPalette(info.opaque, info.transparent);
            writeChunkPLTE(paletteOs, palette);
            writeChunkTRNS(paletteOs, palette);
        } else {
            palette = new ExactOpaquePalette(info.opaque);
            writeChunkPLTE(paletteOs, palette);
        }
        int bits = palette.calculateBitDepth();
        int rowBytes = Math.addExact(Math.toIntExact(((long) width * bits + 7) / 8), 1);
        RowEncoder encoder = (row, rows, data) -> writePaletteRows(
                info.pixels(),
                row * width,
                width,
                rows,
                rowBytes,
                bits,
                palette,
                data
        );
        paletteOs.write(compressRows(
                width,
                height,
                info.pixels().length,
                rowBytes,
                palette,
                compressor,
                encoder
        ));
        return Pair.of(palette, paletteOs.toByteArray());
    }

    private static void writePaletteRows(int[] pixels, int rowOffset, int width, int rows, int rowBytes,
                                         int bitsPerIndex, Palette palette, byte[] data) {
        for (int y = 0; y < rows; y++) {
            int offset = y * rowBytes;
            data[offset++] = (byte) FilterType.NONE.ordinal();

            // 根据位深度选择相应的处理方法
            switch (bitsPerIndex) {
                case 4 -> process4Bit(pixels, rowOffset, width, data, offset, palette);
                case 2 -> process2Bit(pixels, rowOffset, width, data, offset, palette);
                case 1 -> process1Bit(pixels, rowOffset, width, data, offset, palette);
                default -> process8Bit(pixels, rowOffset, width, data, offset, palette);
            }
            rowOffset += width;
        }
    }

    // 处理8位深度：每个索引占1字节
    private static void process8Bit(int[] pixels, int rowOffset, int width, byte[] data, int offset, Palette palette) {
        for (int x = 0; x < width; x++) {
            final int argb = pixels[rowOffset + x];
            final int index = palette.getPaletteIndex(argb);
            data[offset++] = (byte) index;
        }
    }

    // 处理4位深度：每2个索引打包到1字节中
    private static void process4Bit(int[] pixels, int rowOffset, int width, byte[] data, int offset, Palette palette) {
        for (int x = 0; x < width; x += 2) {
            final int argb1 = pixels[rowOffset + x];
            final int index1 = palette.getPaletteIndex(argb1);

            if (x + 1 < width) {
                final int argb2 = pixels[rowOffset + x + 1];
                final int index2 = palette.getPaletteIndex(argb2);
                // 将两个4位索引打包到一个字节中
                byte packed = (byte) ((index1 << 4) | index2);
                data[offset++] = packed;
            } else {
                // 如果是奇数宽度，最后一个像素单独处理
                byte packed = (byte) (index1 << 4);
                data[offset++] = packed;
            }
        }
    }

    // 处理2位深度：每4个索引打包到1字节中
    private static void process2Bit(int[] pixels, int rowOffset, int width, byte[] data, int offset, Palette palette) {
        for (int x = 0; x < width; x += 4) {
            int packed = 0;
            for (int i = 0; i < 4; i++) {
                if (x + i < width) {
                    final int argb = pixels[rowOffset + x + i];
                    final int index = palette.getPaletteIndex(argb);
                    packed |= (index << (6 - i * 2)) & 0xFF;
                }
            }
            data[offset++] = (byte) packed;
        }
    }

    // 处理1位深度：每8个索引打包到1字节中
    private static void process1Bit(int[] pixels, int rowOffset, int width, byte[] data, int offset, Palette palette) {
        for (int x = 0; x < width; x += 8) {
            int packed = 0;
            for (int i = 0; i < 8; i++) {
                if (x + i < width) {
                    final int argb = pixels[rowOffset + x + i];
                    final int index = palette.getPaletteIndex(argb);
                    packed |= (index << (7 - i));
                }
            }
            data[offset++] = (byte) packed;
        }
    }

    private static byte[] compressImageZopfli(int height, int rowBytes, RowEncoder encoder, int iterations) throws IOException {
        byte[] uncompressed = new byte[Math.multiplyExact(height, rowBytes)];
        encoder.encode(0, height, uncompressed);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZopfliOutputStream dos = new ZopfliOutputStream(baos, new Options(Options.OutputFormat.ZLIB, Options.BlockSplitting.FIRST, iterations))) {
            dos.write(uncompressed);
        } catch (IOException e) {
            throw new IOException("Compression failed", e);
        }
        byte[] compressedData = baos.toByteArray();
        int chunkSize = 32 * 1024;
        for (int index = 0; index < compressedData.length; index += chunkSize) {
            int length = Math.min(chunkSize, compressedData.length - index);
            writeChunkIDAT(output, compressedData, index, length);
        }
        return output.toByteArray();
    }

    private static byte[] compressImageStandard(int height, int rowBytes, RowEncoder encoder) throws IOException {
        try (DeflateBuffer compressor = new DeflateBuffer()) {
            return compressor.compress(height, rowBytes, encoder);
        }
    }

    public static final class ArgbWriter implements AutoCloseable {
        private final DeflateBuffer compressor = new DeflateBuffer();
        private final ByteArrayOutputStream image = new ByteArrayOutputStream();

        public void write(OutputStream output, int width, int height, int[] pixels) throws IOException {
            this.encodeImage(width, height, pixels);
            this.image.writeTo(output);
        }

        public byte[] encode(int width, int height, int[] pixels) throws IOException {
            this.encodeImage(width, height, pixels);
            return this.image.toByteArray();
        }

        private void encodeImage(int width, int height, int[] pixels) throws IOException {
            validateArgb(width, height, pixels);
            this.image.reset();
            PngOptimizer.write(this.image, width, height, pixels, this.compressor);
        }

        @Override
        public void close() {
            this.compressor.close();
        }
    }

    @FunctionalInterface
    private interface RowCompressor {
        byte[] compress(int height, int rowBytes, RowEncoder encoder) throws IOException;
    }

    private static final class DeflateBuffer extends ByteArrayOutputStream implements RowCompressor {
        private final Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
        private final DeflaterOutputStream compressed = new DeflaterOutputStream(this, this.deflater);
        private final ByteArrayOutputStream chunks = new ByteArrayOutputStream();
        private byte[] data;

        @Override
        public byte[] compress(int height, int rowBytes, RowEncoder encoder) throws IOException {
            int rowsPerChunk = Math.min(height, Math.max(1, (64 * 1024) / rowBytes));
            int length = rowsPerChunk * rowBytes;
            if (this.data == null || this.data.length < length) {
                this.data = new byte[length];
            }
            // Each candidate needs a complete, independent zlib stream.
            this.deflater.reset();
            this.reset();
            for (int row = 0; row < height; row += rowsPerChunk) {
                int rows = Math.min(rowsPerChunk, height - row);
                encoder.encode(row, rows, this.data);
                this.compressed.write(this.data, 0, rows * rowBytes);
            }
            this.compressed.finish();

            this.chunks.reset();
            int chunkSize = 32 * 1024;
            for (int index = 0; index < this.count; index += chunkSize) {
                writeChunkIDAT(this.chunks, this.buf, index, Math.min(chunkSize, this.count - index));
            }
            return this.chunks.toByteArray();
        }

        @Override
        public void close() {
            this.deflater.end();
        }
    }

    @FunctionalInterface
    private interface RowEncoder {
        void encode(int row, int rows, byte[] data);
    }

    private static void writeChunkIDAT(final OutputStream os, final byte[] bytes, int offset, int length) throws IOException {
        writeChunk(os, IDAT, bytes, offset, length);
    }

    private static void writeChunkIEND(final OutputStream os) throws IOException {
        writeChunk(os, IEND, null);
    }

    private static void writeChunkTRNS(final OutputStream os, final Palette palette) throws IOException {
        int transparentColors = 0;
        while (transparentColors < palette.length() && (palette.getEntry(transparentColors) >>> 24) < 255) {
            transparentColors++;
        }

        if (transparentColors == 0) {
            return;
        }

        final byte[] bytes = new byte[transparentColors];
        for (int i = 0; i < transparentColors; i++) {
            bytes[i] = (byte) (palette.getEntry(i) >>> 24);
        }

        writeChunk(os, tRNS, bytes);
    }

    private static void writeChunkPLTE(final OutputStream os, final Palette palette) throws IOException {
        final int length = palette.length();
        final byte[] bytes = new byte[length * 3];
        for (int i = 0; i < length; i++) {
            final int rgb = palette.getEntry(i);
            final int index = i * 3;
            bytes[index + 0] = (byte) (0xff & rgb >> 16);
            bytes[index + 1] = (byte) (0xff & rgb >> 8);
            bytes[index + 2] = (byte) (0xff & rgb >> 0);
        }
        writeChunk(os, PLTE, bytes);
    }

    private static void writeChunkIHDR(final OutputStream os, final ImageHeader value) throws IOException {
        final ByteArrayOutputStream baos = new ByteArrayOutputStream();
        writeInt(baos, value.width);
        writeInt(baos, value.height);
        baos.write(0xff & value.bitDepth);
        baos.write(0xff & value.pngColorType.value);
        baos.write(0xff & value.compressionMethod);
        baos.write(0xff & value.filterMethod);
        baos.write(0xff & value.interlaceMethod.ordinal());
        writeChunk(os, IHDR, baos.toByteArray());
    }

    private static void writeInt(final OutputStream os, final int value) throws IOException {
        os.write(0xff & value >> 24);
        os.write(0xff & value >> 16);
        os.write(0xff & value >> 8);
        os.write(0xff & value >> 0);
    }

    private static void writeChunk(final OutputStream os, final byte[] chunkType, final byte[] data) throws IOException {
        final int dataLength = data == null ? 0 : data.length;
        writeChunk(os, chunkType, data, 0, dataLength);
    }

    private static void writeChunk(final OutputStream os, final byte[] chunkType, final byte[] data, int offset, int length) throws IOException {
        writeInt(os, length);
        os.write(chunkType);
        if (length > 0) {
            os.write(data, offset, length);
        }
        writeInt(os, calculateCRC(chunkType, data, offset, length)); // crc
    }

    public static int calculateCRC(byte[] chunkType, byte[] data) {
        return calculateCRC(chunkType, data, 0, data == null ? 0 : data.length);
    }

    private static int calculateCRC(byte[] chunkType, byte[] data, int offset, int length) {
        CRC32 crc = new CRC32();
        crc.update(chunkType, 0, chunkType.length);
        if (length > 0) {
            crc.update(data, offset, length);
        }
        return (int) crc.getValue();
    }

    enum PngColorType {
        TRUE_COLOR(2), INDEXED_COLOR(3),
        TRUE_COLOR_WITH_ALPHA(6);

        private final int value;

        PngColorType(final int value) {
            this.value = value;
        }

        public int value() {
            return value;
        }
    }

    enum FilterType {
        NONE, SUB, UP, AVERAGE, PAETH
    }

    enum InterlaceMethod {
        NONE, ADAM7
    }

    interface Palette {

        int getEntry(int index);

        int getPaletteIndex(int rgb);

        int length();

        default int calculateBitDepth() {
            int colorCount = length();
            if (colorCount <= 2) return 1;
            if (colorCount <= 4) return 2;
            if (colorCount <= 16) return 4;
            return 8;
        }
    }

    private static int[] sortColors(Int2IntMap colorFrequency) {
        IntArrayList colors = new IntArrayList(colorFrequency.size());
        // Match the previous stream traversal order before sorting equal-frequency colors.
        colorFrequency.keySet().spliterator().forEachRemaining((int color) -> colors.add(color));
        int[] palette = colors.elements();
        IntArrays.stableSort(palette, (a, b) -> Integer.compare(colorFrequency.get(b), colorFrequency.get(a)));
        return palette;
    }

    static class ExactOpaquePalette implements Palette {
        private final int[] palette;                      // 频次排序的颜色数组
        private final Int2IntOpenHashMap colorToIndex;     // 颜色到索引的映射

        public ExactOpaquePalette(final Int2IntMap colorFrequency) {
            this.palette = sortColors(colorFrequency);
            this.colorToIndex = new Int2IntOpenHashMap(palette.length);
            this.colorToIndex.defaultReturnValue(-1);
            for (int i = 0; i < palette.length; i++) {
                this.colorToIndex.put(palette[i], i);
            }
        }

        @Override
        public int getEntry(int index) {
            if (index < 0 || index >= palette.length) {
                throw new IllegalArgumentException("Index out of bounds: " + index);
            }
            return palette[index];
        }

        @Override
        public int getPaletteIndex(int rgb) {
            int index = colorToIndex.get(rgb);
            if (index < 0) {
                throw new IllegalArgumentException("Color not found in palette: 0x" + Integer.toHexString(rgb));
            }
            return index;
        }

        @Override
        public int length() {
            return palette.length;
        }
    }

    static class ExactTransparentPalette implements Palette {
        private final int[] palette;                      // 透明色在前，不透明色在后
        private final Int2IntOpenHashMap colorToIndex;     // 颜色到索引的映射

        public ExactTransparentPalette(final Int2IntMap opaque, final Int2IntMap transparent) {
            // 分别处理透明色和不透明色
            int[] transparentColors = sortColors(transparent);
            int[] opaqueColors = sortColors(opaque);

            // 合并：透明色在前，不透明色在后
            this.palette = new int[transparentColors.length + opaqueColors.length];
            System.arraycopy(transparentColors, 0, this.palette, 0, transparentColors.length);
            System.arraycopy(opaqueColors, 0, this.palette, transparentColors.length, opaqueColors.length);

            this.colorToIndex = new Int2IntOpenHashMap(palette.length);
            this.colorToIndex.defaultReturnValue(-1);
            for (int i = 0; i < palette.length; i++) {
                this.colorToIndex.put(palette[i], i);
            }
        }

        @Override
        public int getEntry(int index) {
            if (index < 0 || index >= palette.length) {
                throw new IllegalArgumentException("Index out of bounds: " + index);
            }
            return palette[index];
        }

        @Override
        public int getPaletteIndex(int rgb) {
            int index = colorToIndex.get(rgb);
            if (index < 0) {
                throw new IllegalArgumentException("Color not found in palette: 0x" + Integer.toHexString(rgb));
            }
            return index;
        }

        @Override
        public int length() {
            return palette.length;
        }
    }

    record ImageData(PngColorType colorType, byte bitDepth, byte[] data) {
    }

    record ImageHeader(int width, int height, byte bitDepth, PngColorType pngColorType, byte compressionMethod, byte filterMethod, InterlaceMethod interlaceMethod) {
    }

    record ImageColorInfo(int[] pixels, Int2IntMap opaque, Int2IntMap transparent, boolean hasAlpha, boolean hasPalette) {
    }
}
