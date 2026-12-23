package net.momirealms.craftengine.core.util;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.List;
import java.util.function.Function;

public final class ImageUtils {

    private ImageUtils() {
    }

    public static final class PixelDigest {
        private int[] row = new int[0];
        private ByteBuffer bytes = ByteBuffer.allocate(8);

        public void update(MessageDigest digest, BufferedImage image) {
            int width = image.getWidth();
            int height = image.getHeight();
            if (this.row.length < width) {
                this.row = new int[width];
                this.bytes = ByteBuffer.allocate(Math.max(8, width * Integer.BYTES));
            }
            digest.update(this.bytes.clear().putInt(width).putInt(height).flip());
            for (int y = 0; y < height; y++) {
                image.getRGB(
                        0,
                        y,
                        width,
                        1,
                        this.row,
                        0,
                        width
                );
                this.bytes.clear();
                for (int x = 0; x < width; x++) {
                    this.bytes.putInt(this.row[x]);
                }
                digest.update(this.bytes.flip());
            }
        }
    }

    public static BufferedImage resize(BufferedImage image, int width, int height) {
        BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = result.createGraphics();
        graphics.setComposite(AlphaComposite.Src);
        graphics.drawImage(image, 0, 0, width, height, null);
        graphics.dispose();
        return result;
    }

    public static void extrude(int[] pixels, int stride, int start, int width, int height) {
        for (int y = 0; y < height; y++) {
            int row = start + y * stride;
            pixels[row - 1] = pixels[row];
            pixels[row + width] = pixels[row + width - 1];
        }
        System.arraycopy(pixels, start - 1, pixels, start - stride - 1, width + 2);
        System.arraycopy(pixels, start + (height - 1) * stride - 1, pixels, start + height * stride - 1, width + 2);
    }

    public static int scaledDimension(int length, int longestSide, int target) {
        return longestSide <= target ? length : Math.max(1, (int) ((long) length * target / longestSide));
    }

    public static BufferedImage resizeNearest(BufferedImage sheet, int frameWidth, int frameHeight, int width, int height) {
        int columns = sheet.getWidth() / frameWidth;
        int rows = sheet.getHeight() / frameHeight;
        BufferedImage result = new BufferedImage(columns * width, rows * height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = result.createGraphics();
        try {
            graphics.setComposite(AlphaComposite.Src);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            for (int row = 0; row < rows; row++) {
                for (int column = 0; column < columns; column++) {
                    graphics.drawImage(
                            sheet,
                            column * width,
                            row * height,
                            (column + 1) * width,
                            (row + 1) * height,
                            column * frameWidth,
                            row * frameHeight,
                            (column + 1) * frameWidth,
                            (row + 1) * frameHeight,
                            null
                    );
                }
            }
        } finally {
            graphics.dispose();
        }
        return result;
    }

    public static BufferedImage crop(BufferedImage image, float x, float y, float width, float height) {
        BufferedImage result = new BufferedImage((int) width, (int) height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = result.createGraphics();
        graphics.setComposite(AlphaComposite.Src);
        graphics.drawImage(image, 0, 0, (int) width, (int) height, (int) x, (int) y, (int) (x + width), (int) (y + height), null);
        graphics.dispose();
        return result;
    }

    public static BufferedImage flip(BufferedImage image, boolean horizontal, boolean vertical) {
        int width = image.getWidth();
        int height = image.getHeight();
        BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                result.setRGB(horizontal ? width - x - 1 : x, vertical ? height - y - 1 : y, image.getRGB(x, y));
            }
        }
        return result;
    }

    public static BufferedImage rotate(BufferedImage image, int angle) {
        int quarters = Math.floorMod(angle, 360) / 90;
        int width = image.getWidth();
        int height = image.getHeight();
        boolean swap = quarters % 2 != 0;
        BufferedImage result = new BufferedImage(swap ? height : width, swap ? width : height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int pixel = image.getRGB(x, y);
                switch (quarters) {
                    case 1 -> result.setRGB(y, width - 1 - x, pixel);
                    case 2 -> result.setRGB(width - 1 - x, height - 1 - y, pixel);
                    case 3 -> result.setRGB(height - 1 - y, x, pixel);
                    default -> result.setRGB(x, y, pixel);
                }
            }
        }
        return result;
    }

    public static BufferedImage tint(BufferedImage image, int color) {
        BufferedImage result = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int pixel = image.getRGB(x, y);
                int grey = Math.round(0.2126f * ((pixel >>> 16) & 255) + 0.7152f * ((pixel >>> 8) & 255) + 0.0722f * (pixel & 255));
                int red = Math.round(grey * ((color >>> 16) & 255) / 255f);
                int green = Math.round(grey * ((color >>> 8) & 255) / 255f);
                int blue = Math.round(grey * (color & 255) / 255f);
                result.setRGB(x, y, (pixel & 0xff000000) | (red << 16) | (green << 8) | blue);
            }
        }
        return result;
    }

    public static BufferedImage multiplyColor(BufferedImage image, int color) {
        BufferedImage result = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                result.setRGB(x, y, multiplyColor(image.getRGB(x, y), color));
            }
        }
        return result;
    }

    public static int multiplyColor(int pixel, int color) {
        int red = ((pixel >>> 16) & 255) * ((color >>> 16) & 255) / 255;
        int green = ((pixel >>> 8) & 255) * ((color >>> 8) & 255) / 255;
        int blue = (pixel & 255) * (color & 255) / 255;
        return (pixel & 0xff000000) | (red << 16) | (green << 8) | blue;
    }

    public static BufferedImage composite(List<BufferedImage> layers) {
        return composite(layers, Function.identity());
    }

    public static <T> BufferedImage composite(List<T> layers, Function<? super T, BufferedImage> image) {
        if (layers.size() == 1) {
            return image.apply(layers.getFirst());
        }
        int width = 1;
        int height = 1;
        for (T layer : layers) {
            BufferedImage source = image.apply(layer);
            width = Math.max(width, source.getWidth());
            height = Math.max(height, source.getHeight());
        }
        BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = result.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            for (T layer : layers) {
                graphics.drawImage(image.apply(layer), 0, 0, width, height, null);
            }
        } finally {
            graphics.dispose();
        }
        return result;
    }

    public static void writePng(BufferedImage image, Path path) throws IOException {
        Files.createDirectories(path.getParent());
        try (OutputStream output = Files.newOutputStream(path)) {
            writePng(image, output);
        }
    }

    public static void writePng(BufferedImage image, OutputStream output) throws IOException {
        new PngOptimizer(image, 0).write(output);
    }

    public static void writeTga(BufferedImage image, Path path) throws IOException {
        checkTgaSize(image);
        Files.createDirectories(path.getParent());
        try (OutputStream output = Files.newOutputStream(path)) {
            writeTgaPixels(image, output);
        }
    }

    public static void writeTga(BufferedImage image, OutputStream output) throws IOException {
        checkTgaSize(image);
        writeTgaPixels(image, output);
    }

    private static void checkTgaSize(BufferedImage image) throws IOException {
        if (image.getWidth() > 65535 || image.getHeight() > 65535) {
            throw new IOException("TGA dimensions exceed 65535");
        }
    }

    private static void writeTgaPixels(BufferedImage image, OutputStream output) throws IOException {
        int width = image.getWidth();
        int height = image.getHeight();
        byte[] header = new byte[18];
        header[2] = 2;
        header[12] = (byte) width;
        header[13] = (byte) (width >>> 8);
        header[14] = (byte) height;
        header[15] = (byte) (height >>> 8);
        header[16] = 32;
        header[17] = 0x28;
        output.write(header);
        byte[] row = new byte[width * 4];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int pixel = image.getRGB(x, y);
                int offset = x * 4;
                row[offset] = (byte) pixel;
                row[offset + 1] = (byte) (pixel >>> 8);
                row[offset + 2] = (byte) (pixel >>> 16);
                row[offset + 3] = (byte) (pixel >>> 24);
            }
            output.write(row);
        }
    }
}
