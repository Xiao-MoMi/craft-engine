package net.momirealms.craftengine.bedrock;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;

public final class PlayerHeadTexture {
    private PlayerHeadTexture() {
    }

    public static BufferedImage fromRgba(byte[] rgba, int width) {
        BufferedImage head = new BufferedImage(width, width, BufferedImage.TYPE_INT_ARGB);
        IntBuffer source = ByteBuffer.wrap(rgba).asIntBuffer();
        int[] pixels = ((DataBufferInt) head.getRaster().getDataBuffer()).getData();
        int size = width / 8;
        // 上排只取两层的顶、底面，下排取四个侧面，不发送皮肤的其他区域。
        for (int y = 0; y < size; y++) {
            int row = y * width;
            copyRow(source, pixels, row + size, 2 * size);
            copyRow(source, pixels, row + 5 * size, 2 * size);
            copyRow(source, pixels, row + size * width, width);
        }
        return head;
    }

    private static void copyRow(IntBuffer source, int[] pixels, int start, int length) {
        for (int i = start; i < start + length; i++) {
            pixels[i] = Integer.rotateRight(source.get(i), 8);
        }
    }

    public static BufferedImage face(BufferedImage head) {
        int size = Math.max(1, head.getWidth() / 8);
        BufferedImage face = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = face.createGraphics();
        try {
            graphics.drawImage(head, -size, -size, null);
            graphics.drawImage(head, -5 * size, -size, null);
        } finally {
            graphics.dispose();
        }
        return face;
    }
}
