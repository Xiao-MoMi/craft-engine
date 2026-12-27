package net.momirealms.craftengine.core.pack.equipment3d;

import net.momirealms.craftengine.core.util.PngOptimizer;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;

record Equipment3DImage(int width, int height, int[] pixels) {

    static Equipment3DImage decode(String source) throws IOException {
        byte[] bytes = Base64.getMimeDecoder().decode(source.substring(source.indexOf(',') + 1));
        BufferedImage image = PngOptimizer.readPng(new ByteArrayInputStream(bytes));
        if (image == null) {
            throw new IOException("Invalid embedded equipment texture");
        }
        return new Equipment3DImage(image.getWidth(), image.getHeight(), PngOptimizer.readPixels(image));
    }

    void write(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        try (OutputStream output = Files.newOutputStream(file)) {
            PngOptimizer.writeArgb(output, this.width, this.height, this.pixels);
        }
    }

    byte[] encode(PngOptimizer.ArgbWriter writer) throws IOException {
        return writer.encode(this.width, this.height, this.pixels);
    }
}
