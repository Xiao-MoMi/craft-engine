package net.momirealms.craftengine.bedrock.geyser.pack;

import net.momirealms.craftengine.bedrock.BedrockPackLayout;
import net.momirealms.craftengine.bedrock.PlayerHeadTexture;
import org.geysermc.geyser.api.pack.ResourcePack;
import org.geysermc.geyser.session.auth.BedrockClientData;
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

    public static byte[] collected(Path cached) throws IOException {
        BufferedImage skull = ImageIO.read(cached.toFile());
        if (skull == null || skull.getWidth() != 48 || skull.getHeight() != 16) {
            throw new IOException("Invalid Geyser skull texture " + cached);
        }
        BufferedImage head = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = head.createGraphics();
        try {
            // Geyser 将头部和帽子各排成一行，每行依次是四个侧面、顶面和底面。
            graphics.setComposite(AlphaComposite.Src);
            for (int layer = 0; layer < 2; layer++) {
                graphics.drawImage(skull.getSubimage(0, layer * 8, 32, 8), layer * 32, 8, null);
                graphics.drawImage(skull.getSubimage(32, layer * 8, 16, 8), layer * 32 + 8, 0, null);
            }
        } finally {
            graphics.dispose();
        }
        return png(head);
    }

    private static byte[] png(BufferedImage image) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(1024);
        try (MemoryCacheImageOutputStream output = new MemoryCacheImageOutputStream(bytes)) {
            ImageIO.write(image, "png", output);
        }
        return bytes.toByteArray();
    }
}
