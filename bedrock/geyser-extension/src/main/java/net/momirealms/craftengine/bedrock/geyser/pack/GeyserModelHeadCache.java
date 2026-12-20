package net.momirealms.craftengine.bedrock.geyser.pack;

import net.momirealms.craftengine.bedrock.AtomicFile;
import net.momirealms.craftengine.bedrock.PlayerHeadList;
import net.momirealms.craftengine.bedrock.geyser.locale.GeyserTranslationManager;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

final class GeyserModelHeadCache {
    private final Path directory;
    private final Set<String> retained = new HashSet<>();

    GeyserModelHeadCache(Path directory) {
        this.directory = directory;
    }

    @Nullable
    byte[] read(String hash) {
        this.retained.add(hash);
        Path file = this.directory.resolve(hash + ".png");
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            byte[] png = Files.readAllBytes(file);
            return GeyserHeadPng.validSkull(png) ? png : null;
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
}
