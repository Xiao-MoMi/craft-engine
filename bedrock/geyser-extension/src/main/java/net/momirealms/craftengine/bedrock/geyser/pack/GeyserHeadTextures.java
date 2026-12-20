package net.momirealms.craftengine.bedrock.geyser.pack;

import net.momirealms.craftengine.bedrock.BedrockPackLayout;
import net.momirealms.craftengine.bedrock.PlayerHeadTexture;
import org.geysermc.geyser.Constants;
import org.geysermc.geyser.api.pack.ResourcePack;
import org.geysermc.geyser.session.auth.BedrockClientData;
import org.geysermc.geyser.skin.SkinProvider;
import org.jetbrains.annotations.Nullable;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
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

    static byte[] collected(String hash) throws IOException {
        BufferedImage skin = SkinProvider.requestImage(Constants.MINECRAFT_SKIN_SERVER_URL + hash, false);
        return png(PlayerHeadTexture.crop(skin));
    }

    static byte[] optimize(byte[] original) throws IOException {
        if (!GeyserHeadPng.validSkull(original)) {
            return original;
        }
        BufferedImage image = decode(original);
        if (!image.getColorModel().getColorSpace().isCS_sRGB() || image.getColorModel().getComponentSize(0) > 8) {
            return original;
        }
        int[] pixels = pixels(image);
        byte[] optimized = GeyserHeadPng.indexed(image.getWidth(), image.getHeight(), pixels);
        if (optimized == null || optimized.length >= original.length) {
            return original;
        }
        return Arrays.equals(pixels, pixels(decode(optimized))) ? optimized : original;
    }

    private static BufferedImage decode(byte[] png) throws IOException {
        return ImageIO.read(new MemoryCacheImageInputStream(new ByteArrayInputStream(png)));
    }

    private static int[] pixels(BufferedImage image) {
        return image.getRGB(
                0,
                0,
                image.getWidth(),
                image.getHeight(),
                null,
                0,
                image.getWidth()
        );
    }

    static byte[] png(BufferedImage image) throws IOException {
        int[] pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        byte[] indexed = GeyserHeadPng.indexed(image.getWidth(), image.getHeight(), pixels);
        if (indexed != null) {
            return indexed;
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(1024);
        try (MemoryCacheImageOutputStream output = new MemoryCacheImageOutputStream(bytes)) {
            ImageIO.write(image, "png", output);
        }
        return bytes.toByteArray();
    }
}
