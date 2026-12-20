package net.momirealms.craftengine.bedrock.geyser.pack;

import net.momirealms.craftengine.bedrock.BedrockPackLayout;
import net.momirealms.craftengine.bedrock.PlayerHeadTexture;
import org.geysermc.geyser.Constants;
import org.geysermc.geyser.api.pack.ResourcePack;
import org.geysermc.geyser.session.auth.BedrockClientData;
import org.geysermc.geyser.skin.SkinProvider;
import org.jetbrains.annotations.Nullable;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

public final class GeyserHeadTextures {
    private GeyserHeadTextures() {
    }

    @Nullable
    public static ResourcePack viewer(@Nullable BedrockClientData data, GeyserPackMetadata pack) throws IOException {
        if (data == null || data.isPersonaSkin()) {
            return null;
        }
        int width = data.getSkinImageWidth();
        int height = data.getSkinImageHeight();
        byte[] rgba = data.getSkinData();
        if ((width != 64 && width != 128) || (height != width && height != width / 2) || rgba == null || rgba.length != width * height * 4) {
            return null;
        }
        BufferedImage head = PlayerHeadTexture.fromRgba(rgba, width);
        byte[] face = png(PlayerHeadTexture.face(head));
        Map<String, byte[]> files = pack.newFiles();
        files.putIfAbsent(BedrockPackLayout.PACK_ICON, face);
        files.put(BedrockPackLayout.VIEWER_HEAD_TEXTURE + ".png", png(head));
        files.put(BedrockPackLayout.VIEWER_FACE_TEXTURE + ".png", face);
        return GeyserMemoryPack.create(files, pack.metadata());
    }

    static byte[] collected(String hash, @Nullable Path cached) throws IOException {
        boolean packed = cached != null;
        BufferedImage source = packed
                ? readSkull(cached)
                : SkinProvider.requestImage(Constants.MINECRAFT_SKIN_SERVER_URL + hash, false);
        BufferedImage head = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = head.createGraphics();
        try {
            // 原图沿用 Geyser 裁图时的默认混合方式，已有缓存直接复制以免半透明像素二次取整。
            if (packed) {
                graphics.setComposite(AlphaComposite.Src);
            }
            drawLayer(graphics, source, 0, packed);
            drawLayer(graphics, source, 1, packed);
        } finally {
            graphics.dispose();
        }
        return png(head);
    }

    private static BufferedImage readSkull(Path cached) throws IOException {
        BufferedImage skull = ImageIO.read(cached.toFile());
        if (skull == null || skull.getWidth() != 48 || skull.getHeight() != 16) {
            throw new IOException("Invalid Geyser skull texture " + cached);
        }
        return skull;
    }

    private static void drawLayer(Graphics2D graphics, BufferedImage source, int layer, boolean packed) {
        // Geyser 将头部和帽子各排成一行，每行依次是四个侧面、顶面和底面。
        int x = layer * 32;
        int sidesX = packed ? 0 : x;
        int sidesY = packed ? layer * 8 : 8;
        int capsX = packed ? 32 : x + 8;
        int capsY = packed ? layer * 8 : 0;
        graphics.drawImage(
                source,
                x,
                8,
                x + 32,
                16,
                sidesX,
                sidesY,
                sidesX + 32,
                sidesY + 8,
                null
        );
        graphics.drawImage(
                source,
                x + 8,
                0,
                x + 24,
                8,
                capsX,
                capsY,
                capsX + 16,
                capsY + 8,
                null
        );
    }

    private static byte[] png(BufferedImage image) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(1024);
        try (MemoryCacheImageOutputStream output = new MemoryCacheImageOutputStream(bytes)) {
            ImageIO.write(image, "png", output);
        }
        return bytes.toByteArray();
    }
}
