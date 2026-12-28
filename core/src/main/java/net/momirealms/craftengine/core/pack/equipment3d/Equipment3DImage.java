package net.momirealms.craftengine.core.pack.equipment3d;

import net.momirealms.craftengine.core.util.PngOptimizer;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;

public record Equipment3DImage(int width, int height, int[] pixels) {

    public static Equipment3DImage decode(String source) throws IOException {
        byte[] bytes = Base64.getMimeDecoder().decode(source.substring(source.indexOf(',') + 1));
        BufferedImage image = PngOptimizer.readPng(new ByteArrayInputStream(bytes));
        if (image == null) {
            throw new IOException("Invalid embedded equipment texture");
        }
        // ImageIO 默认将 RGBA PNG 解码为紧密排列的 ABGR。直接转换整张图，避免逐像素走 ColorModel。
        if (image.getType() == BufferedImage.TYPE_4BYTE_ABGR) {
            byte[] data = ((DataBufferByte) image.getRaster().getDataBuffer()).getData();
            int size = image.getWidth() * image.getHeight();
            if (data.length == size * 4) {
                int[] pixels = new int[size];
                for (int i = 0, j = 0; i < size; i++, j += 4) {
                    pixels[i] = (data[j] << 24) | ((data[j + 3] & 255) << 16) | ((data[j + 2] & 255) << 8) | (data[j + 1] & 255);
                }
                return new Equipment3DImage(image.getWidth(), image.getHeight(), pixels);
            }
        }
        return new Equipment3DImage(image.getWidth(), image.getHeight(), PngOptimizer.readPixels(image));
    }

    public static boolean isPacked(BufferedImage image) {
        return image.getRGB(0, 0) == Equipment3DLayer.MARKER;
    }

    public void write(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        try (OutputStream output = Files.newOutputStream(file)) {
            PngOptimizer.writeArgb(output, this.width, this.height, this.pixels);
        }
    }

    byte[] encode(PngOptimizer.ArgbWriter writer) throws IOException {
        return writer.encode(this.width, this.height, this.pixels);
    }
}
