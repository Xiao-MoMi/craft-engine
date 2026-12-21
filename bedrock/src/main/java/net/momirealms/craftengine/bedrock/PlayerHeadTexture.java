package net.momirealms.craftengine.bedrock;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;

public final class PlayerHeadTexture {
    private static final VarHandle RGBA = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.BIG_ENDIAN);

    private PlayerHeadTexture() {
    }

    public static BufferedImage fromRgba(byte[] rgba, int width) {
        return pack(width / 8, (x, y, w, h, pixels, offset, stride) -> {
            for (int row = 0; row < h; row++) {
                int source = (y + row) * width + x;
                for (int col = 0; col < w; col++) {
                    int color = (int) RGBA.get(rgba, (source + col) * Integer.BYTES);
                    pixels[offset + col] = Integer.rotateRight(color, 8);
                }
                offset += stride;
            }
        });
    }

    public static BufferedImage crop(BufferedImage skin) {
        int width = skin.getWidth();
        if (width % 8 == 0) {
            return pack(width / 8, skin::getRGB);
        }

        // 非标准尺寸的本地贴图先对齐到整数面宽，仅缩放头部所在区域。
        int size = Math.max(1, Math.round(width / 8f));
        BufferedImage aligned = new BufferedImage(8 * size, 2 * size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = aligned.createGraphics();
        try {
            graphics.setComposite(AlphaComposite.Src);
            int height = skin.getHeight() == width ? 8 * size : 4 * size;
            graphics.drawImage(
                    skin,
                    0,
                    0,
                    8 * size,
                    height,
                    null
            );
        } finally {
            graphics.dispose();
        }
        return pack(size, aligned::getRGB);
    }

    private static BufferedImage pack(int size, PixelSource source) {
        int stride = 6 * size;
        BufferedImage head = new BufferedImage(stride, 2 * size, BufferedImage.TYPE_INT_ARGB);
        int[] pixels = ((DataBufferInt) head.getRaster().getDataBuffer()).getData();
        // 与 Geyser 一致，本体和外层各占一行，每行依次为右、前、左、后、顶、底。
        for (int layer = 0; layer < 2; layer++) {
            int x = layer * 4 * size;
            int offset = layer * size * stride;
            source.read(
                    x,
                    size,
                    4 * size,
                    size,
                    pixels,
                    offset,
                    stride
            );
            source.read(
                    x + size,
                    0,
                    2 * size,
                    size,
                    pixels,
                    offset + 4 * size,
                    stride
            );
        }
        return head;
    }

    public static BufferedImage face(BufferedImage head) {
        int size = head.getWidth() / 6;
        BufferedImage face = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = face.createGraphics();
        try {
            graphics.drawImage(head, -size, 0, null);
            graphics.drawImage(head, -size, -size, null);
        } finally {
            graphics.dispose();
        }
        return face;
    }

    @FunctionalInterface
    private interface PixelSource {
        void read(
                int x,
                int y,
                int width,
                int height,
                int[] pixels,
                int offset,
                int stride
        );
    }
}
