package net.momirealms.craftengine.core.pack.bedrock.hud;

import net.momirealms.craftengine.bedrock.BedrockPackFiles;
import net.momirealms.craftengine.core.util.ImageUtils;

import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class BetterHudTextures {
    static final int MAX_TEXTURES = 10_000;
    static final long MAX_PIXELS = 16_777_216L;
    private final List<BufferedImage> images = new ArrayList<>();
    private final Map<ByteBuffer, Integer> indices = new HashMap<>();
    private final ImageUtils.PixelDigest pixels = new ImageUtils.PixelDigest();
    private final MessageDigest digest = BedrockPackFiles.sha256();
    private long used;

    public List<BufferedImage> images() {
        return this.images;
    }

    public boolean fitsVariants(Set<Integer> textures, int copies) {
        if ((long) copies * textures.size() > MAX_TEXTURES - this.images.size()) {
            return false;
        }
        long remaining = MAX_PIXELS - this.used;
        for (int index : textures) {
            BufferedImage image = this.images.get(index);
            remaining -= (long) image.getWidth() * image.getHeight() * copies;
            if (remaining < 0) {
                return false;
            }
        }
        return true;
    }

    public int add(BufferedImage image) {
        int index = this.tryAdd(image);
        if (index < 0) {
            throw new IllegalArgumentException("Exceeded BetterHud texture or pixel budget");
        }
        return index;
    }

    int tryAdd(BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        long area = (long) width * height;
        if (area > MAX_PIXELS) {
            return -1;
        }
        this.digest.reset();
        this.pixels.update(this.digest, image);
        ByteBuffer hash = ByteBuffer.wrap(this.digest.digest());
        Integer existing = this.indices.get(hash);
        if (existing != null) {
            return existing;
        }
        int index = this.images.size();
        if (index >= MAX_TEXTURES || area > MAX_PIXELS - this.used) {
            return -1;
        }
        // BetterHud 的裁片与原图共用像素数组。存入长期快照前解除对大图的引用。
        if (image.getRaster().getParent() != null) {
            image = ImageUtils.crop(image, 0, 0, width, height);
        }
        this.images.add(image);
        this.indices.put(hash, index);
        this.used += area;
        return index;
    }

    public void rollback(int size) {
        if (this.images.size() == size) {
            return;
        }
        while (this.images.size() > size) {
            BufferedImage image = this.images.removeLast();
            this.used -= (long) image.getWidth() * image.getHeight();
        }
        this.indices.values().removeIf(index -> index >= size);
    }
}
