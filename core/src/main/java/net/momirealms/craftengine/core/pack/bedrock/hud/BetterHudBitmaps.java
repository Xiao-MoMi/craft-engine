package net.momirealms.craftengine.core.pack.bedrock.hud;

import net.momirealms.craftengine.core.pack.bedrock.font.Glyph;
import net.momirealms.craftengine.core.util.ClientPngReader;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class BetterHudBitmaps {
    private static final int SOURCE_PIXELS = 4_194_304;
    private final Map<String, byte[]> resources;
    private final LinkedHashMap<Key, BufferedImage> sources = new LinkedHashMap<>(16, 0.75f, true);
    private final Map<BufferedImage, Region> regions = new HashMap<>();
    private final BetterHudTextures textures = new BetterHudTextures();
    private int cachedPixels;

    BetterHudBitmaps(Map<String, byte[]> resources) {
        this.resources = resources;
    }

    List<BufferedImage> finish() {
        this.sources.clear();
        this.regions.clear();
        this.cachedPixels = 0;
        return this.textures.images();
    }

    BufferedImage source(Key key) throws IOException {
        BufferedImage image = this.sources.get(key);
        if (image == null) {
            byte[] data = this.resources.get("assets/" + key.namespace() + "/textures/" + key.value());
            if (data == null) {
                throw new IOException("Missing bitmap " + key);
            }
            // 在解码前检查 PNG 的 IHDR，单张源图也不能突破整包的像素预算。
            if (data.length < 24) {
                throw new IOException("Incomplete bitmap " + key);
            }
            ByteBuffer header = ByteBuffer.wrap(data);
            int width = header.getInt(16);
            int height = header.getInt(20);
            if (width <= 0 || height <= 0 || (long) width * height > BetterHudTextures.MAX_PIXELS) {
                throw new IOException("Invalid or oversized bitmap " + key);
            }
            image = ClientPngReader.read(new ByteArrayInputStream(data));
            if (image == null) {
                throw new IOException("Invalid bitmap " + key);
            }
            int area = width * height;
            if (area <= SOURCE_PIXELS) {
                // 字库图通常只用于测宽。按像素限制最近使用的源图，同时解除裁片缓存对淘汰图的引用。
                while (this.cachedPixels + area > SOURCE_PIXELS || this.sources.size() >= 256) {
                    BufferedImage removed = this.sources.pollFirstEntry().getValue();
                    this.cachedPixels -= removed.getWidth() * removed.getHeight();
                    this.regions.remove(removed);
                }
                this.sources.put(key, image);
                this.cachedPixels += area;
            }
        }
        return image;
    }

    @Nullable
    Region crop(Glyph glyph) {
        // 透明边参与 Java 字形步进，裁切只改变绘制偏移与贴图尺寸。
        BufferedImage image = glyph.image();
        boolean single = glyph.width() == image.getWidth() && glyph.sourceHeight() == image.getHeight()
                && (long) image.getWidth() * image.getHeight() <= SOURCE_PIXELS;
        if (single) {
            Region cached = this.regions.get(image);
            if (cached != null) {
                return cached;
            }
        }
        int left = glyph.actualWidth();
        int top = glyph.sourceHeight();
        int bottom = 0;
        for (int row = 0; row < glyph.sourceHeight(); row++) {
            for (int column = 0; column < glyph.actualWidth(); column++) {
                if ((image.getRGB(glyph.x() + column, glyph.y() + row) >>> 24) != 0) {
                    left = Math.min(left, column);
                    top = Math.min(top, row);
                    bottom = row + 1;
                    break;
                }
            }
        }

        int x = glyph.x() + left;
        int y = glyph.y() + top;
        int width = glyph.actualWidth() - left;
        int height = bottom - top;
        BufferedImage texture = width == image.getWidth() && height == image.getHeight() ? image : image.getSubimage(x, y, width, height);
        int index = this.textures.tryAdd(texture);
        if (index < 0) {
            return null;
        }
        Region region = new Region(index, left, top, width, height);
        if (single) {
            this.regions.put(image, region);
        }
        return region;
    }

    record Region(int texture, int left, int top, int width, int height) {
    }
}
