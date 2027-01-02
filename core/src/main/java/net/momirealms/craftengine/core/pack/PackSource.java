package net.momirealms.craftengine.core.pack;

import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.ZipUtils;
import net.momirealms.sparrow.yaml.YamlDocument;
import net.momirealms.sparrow.yaml.route.Route;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public record PackSource(Path path, PackSourceType type, @Nullable String owner) {

    private static final List<String> CONTENT_FOLDERS = List.of("configuration", "resourcepack", "script", "blueprint");

    public PackSource(Path path) {
        this(path, PackSourceType.of(false, isZipName(path.getFileName().toString()) && Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)));
    }

    public PackSource(Path path, PackSourceType type) {
        this(path, type, null);
    }

    static boolean isPackDirectory(Path folder) {
        if (Files.isRegularFile(folder.resolve("pack.yml"), LinkOption.NOFOLLOW_LINKS)) {
            return true;
        }
        for (String name : CONTENT_FOLDERS) {
            if (Files.isDirectory(folder.resolve(name), LinkOption.NOFOLLOW_LINKS)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isValidName(String name) {
        if (name.isBlank() || name.startsWith(".") || name.contains("/") || name.contains("\\") || name.contains(":")) {
            return false;
        }
        try {
            return Path.of(name).getNameCount() == 1;
        } catch (InvalidPathException e) {
            return false;
        }
    }

    static boolean isPlainDirectory(Path directory) throws IOException {
        BasicFileAttributes attributes = Files.readAttributes(directory, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        return attributes.isDirectory() && !attributes.isOther();
    }

    public String name() {
        return this.path.getFileName().toString();
    }

    static boolean isZipName(String name) {
        return name.toLowerCase(Locale.ROOT).endsWith(".zip");
    }

    public boolean isArchive() {
        return isZipName(this.name()) && Files.isRegularFile(this.path, LinkOption.NOFOLLOW_LINKS);
    }

    public String defaultNamespace() {
        return this.defaultId();
    }

    public String defaultId() {
        String name = this.name();
        return this.type.archive() ? name.substring(0, name.length() - 4) : name;
    }

    ConfigSection archiveMetadata() throws IOException {
        if (this.path.getFileSystem() != FileSystems.getDefault()) {
            try (FileSystem archive = FileSystems.newFileSystem(this.path)) {
                if (!isPackDirectory(archive.getPath("/"))) {
                    throw new IOException("No pack metadata or content folders at ZIP root");
                }
                return PackManifest.readMetadata(archive.getPath("/pack.yml"));
            }
        }
        try (ZipFile archive = new ZipFile(this.path.toFile())) {
            ZipEntry metadata = archive.getEntry("pack.yml");
            if (metadata != null && !metadata.isDirectory()) {
                try (InputStream input = archive.getInputStream(metadata)) {
                    return PackManifest.readMetadata(this.path.resolve("pack.yml"), input);
                }
            }
            // ZIP writers may omit directory entries entirely.
            Enumeration<? extends ZipEntry> entries = archive.entries();
            while (entries.hasMoreElements()) {
                String name = entries.nextElement().getName();
                int slash = name.indexOf('/');
                if (slash > 0 && CONTENT_FOLDERS.contains(name.substring(0, slash))) {
                    return ConfigSection.ofRoot(Map.of());
                }
            }
            throw new IOException("No pack metadata or content folders at ZIP root");
        }
    }

    public Path loadArchive(FileSystem fileSystem) throws IOException {
        this.archiveMetadata();
        return this.extractArchive(fileSystem, this.name());
    }

    Path extractArchive(FileSystem fileSystem, String relativePath) throws IOException {
        Path folder = fileSystem.getPath("resources", relativePath).toAbsolutePath();
        ZipUtils.decompress(this.path, folder);
        return folder;
    }

    boolean isEditableIn(Path resources) throws IOException {
        Path root = resources.toAbsolutePath().normalize();
        Path file = this.path.toAbsolutePath().normalize();
        if (this.type.external() || !file.startsWith(root) || file.equals(root) || !Files.isDirectory(root)) {
            return false;
        }
        // Recheck each component before writing. An administrator may have moved a group since the scan.
        Path parent = root;
        Path relative = root.relativize(file);
        for (int index = 0; index < relative.getNameCount() - 1; index++) {
            String segment = relative.getName(index).toString();
            parent = parent.resolve(segment);
            if (!isValidName(segment) || !isPlainDirectory(parent) || isPackDirectory(parent)) {
                return false;
            }
        }
        return isValidName(this.name()) && (this.type.archive() ? this.isArchive() : (isPlainDirectory(file) && isPackDirectory(file)));
    }

    public void setEnabled(Config config, boolean enabled) throws IOException {
        this.setEnabled(config, enabled, null);
    }

    boolean setEnabled(Config config, boolean enabled, @Nullable String expectedId) throws IOException {
        if (this.type.external()) {
            throw new IOException("Cannot modify an external resource pack " + this.path);
        }
        BasicFileAttributes attributes = Files.readAttributes(this.path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (attributes.isOther() || attributes.isSymbolicLink()) {
            throw new IOException("Cannot modify a linked resource pack " + this.path);
        }
        if (this.isArchive()) {
            try (FileSystem archive = FileSystems.newFileSystem(this.path)) {
                return this.writeEnabled(config, archive.getPath("/"), enabled, expectedId);
            }
        }
        return this.writeEnabled(config, this.path, enabled, expectedId);
    }

    private boolean writeEnabled(Config config, Path root, boolean enabled, @Nullable String expectedId) throws IOException {
        Path metadata = root.resolve("pack.yml");
        if (expectedId != null) {
            try {
                if (!expectedId.equals(PackManifest.readMetadata(metadata).getString("id", this.defaultId()))) {
                    return false;
                }
            } catch (RuntimeException e) {
                throw new IOException("Invalid pack metadata in " + this.path, e);
            }
        }
        if (Files.notExists(metadata, LinkOption.NOFOLLOW_LINKS)) {
            if (!isPackDirectory(root)) {
                throw new IOException("Missing pack content in " + this.path);
            }
            Files.writeString(metadata, "enable: " + enabled + "\n", StandardOpenOption.CREATE_NEW);
            return true;
        }
        if (!Files.isRegularFile(metadata, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Invalid resource pack metadata " + metadata);
        }
        YamlDocument document = config.loadYamlData(metadata);
        if (document == null) {
            throw new IOException("Failed to read " + metadata);
        }
        document.set(Route.from("enable"), enabled);
        document.save(metadata);
        return true;
    }
}
