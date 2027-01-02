package net.momirealms.craftengine.core.pack;

import com.google.common.jimfs.Configuration;
import com.google.common.jimfs.Jimfs;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.function.Consumer;

final class PackArchiveCache implements AutoCloseable {
    private final Map<Path, Archive> archives = new HashMap<>();
    private final Consumer<FileSystem> release;
    private final boolean preflight;

    PackArchiveCache(Consumer<FileSystem> release, boolean preflight) {
        this.release = release;
        this.preflight = preflight;
    }

    @Nullable
    Pack find(PackSource source, BasicFileAttributes attributes) {
        Archive cached = this.archives.get(source.path());
        if (cached != null && cached.pack.source().equals(source) && cached.modified.equals(attributes.lastModifiedTime()) && cached.size == attributes.size()) {
            return cached.pack;
        }
        return null;
    }

    Pack open(PackSource source, BasicFileAttributes attributes, Path resources, PackManifest manifest) throws IOException {
        // Preflight reads the archive in place. Live packs need a writable copy for the lifetime of the registry.
        FileSystem fs = this.preflight ? FileSystems.newFileSystem(source.path()) : Jimfs.newFileSystem(Configuration.forCurrentPlatform());
        try {
            String relative = source.type().external() ? source.name() : resources.relativize(source.path()).toString();
            Path folder = this.preflight ? fs.getPath("/") : source.extractArchive(fs, relative);
            Pack pack = manifest.bind(source, folder);
            Archive previous = this.archives.put(source.path(), new Archive(attributes.lastModifiedTime(), attributes.size(), pack));
            if (previous != null) {
                this.release.accept(previous.pack.folder().getFileSystem());
            }
            return pack;
        } catch (IOException | RuntimeException e) {
            try {
                fs.close();
            } catch (IOException closeException) {
                e.addSuppressed(closeException);
            }
            throw e;
        }
    }

    void retain(PackRegistry registry) {
        Iterator<Archive> archives = this.archives.values().iterator();
        while (archives.hasNext()) {
            Pack archived = archives.next().pack;
            Pack selected = registry.pack(archived.id());
            if (selected == null || !selected.folder().equals(archived.folder())) {
                archives.remove();
                this.release.accept(archived.folder().getFileSystem());
            }
        }
    }

    @Override
    public void close() {
        for (Archive archive : this.archives.values()) {
            this.release.accept(archive.pack.folder().getFileSystem());
        }
        this.archives.clear();
    }

    private record Archive(FileTime modified, long size, Pack pack) {}
}
