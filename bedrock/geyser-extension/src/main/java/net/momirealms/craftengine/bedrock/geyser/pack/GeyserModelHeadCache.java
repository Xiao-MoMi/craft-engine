package net.momirealms.craftengine.bedrock.geyser.pack;

import net.momirealms.craftengine.bedrock.AtomicFile;
import net.momirealms.craftengine.bedrock.PlayerHeadList;
import net.momirealms.craftengine.bedrock.geyser.locale.GeyserTranslationManager;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.CRC32;

final class GeyserModelHeadCache {
    private static final long PNG_SIGNATURE = 0x89504e470d0a1a0aL;
    private static final int IHDR = 0x49484452;
    private static final int IDAT = 0x49444154;
    private static final int IEND = 0x49454e44;
    private final Path directory;
    private final Set<String> retained = new HashSet<>();

    GeyserModelHeadCache(Path directory) {
        this.directory = directory;
    }

    void retain(String hash) {
        this.retained.add(hash);
    }

    @Nullable
    byte[] read(String hash) {
        Path file = this.directory.resolve(hash + ".png");
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            byte[] png = Files.readAllBytes(file);
            return valid(png) ? png : null;
        } catch (IOException exception) {
            GeyserTranslationManager.warn("extension.head_cache_failed", exception, file);
            return null;
        }
    }

    void write(String hash, byte[] png) {
        Path file = this.directory.resolve(hash + ".png");
        try {
            AtomicFile.write(file, output -> output.write(png));
        } catch (IOException exception) {
            GeyserTranslationManager.warn("extension.head_cache_failed", exception, file);
        }
    }

    void prune() {
        if (!Files.isDirectory(this.directory, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        try (DirectoryStream<Path> files = Files.newDirectoryStream(this.directory, "*.png")) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                String hash = name.substring(0, name.length() - 4);
                if (PlayerHeadList.isValidHash(hash) && !this.retained.contains(hash) && Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                    Files.deleteIfExists(file);
                }
            }
        } catch (IOException | DirectoryIteratorException exception) {
            GeyserTranslationManager.warn("extension.head_cache_failed", exception, this.directory);
        }
    }

    private static boolean valid(byte[] png) {
        // 缓存只存本扩展编码的 PNG。检查尺寸和各块校验值，命中时直接复用原字节。
        ByteBuffer data = ByteBuffer.wrap(png);
        if (png.length < 33 || data.getLong(0) != PNG_SIGNATURE || data.getInt(8) != 13 || data.getInt(12) != IHDR || data.getInt(16) != 64 || data.getInt(20) != 64) {
            return false;
        }
        CRC32 crc = new CRC32();
        boolean pixels = false;
        for (int offset = 8; offset <= png.length - 12;) {
            int length = data.getInt(offset);
            if (length < 0 || length > png.length - offset - 12) {
                return false;
            }
            crc.reset();
            crc.update(png, offset + 4, length + 4);
            if ((int) crc.getValue() != data.getInt(offset + 8 + length)) {
                return false;
            }
            int type = data.getInt(offset + 4);
            offset += length + 12;
            if (type == IEND) {
                return pixels && length == 0 && offset == png.length;
            }
            pixels |= type == IDAT && length > 0;
        }
        return false;
    }
}
