package net.momirealms.craftengine.core.util;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.momirealms.craftengine.core.pack.Identifier;
import org.jetbrains.annotations.NotNull;

import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;

public final class FileUtils {
    private FileUtils() {}

    public static boolean isAbsolute(final String path) {
        return path.startsWith("/") || path.matches("^[A-Za-z]:\\\\.*");
    }

    public static String getExtension(Path path) {
        final String name = path.getFileName().toString();
        int index = name.lastIndexOf('.');
        if (index == -1) {
            return "";
        } else {
            return name.substring(index + 1);
        }
    }

    public static String pathWithoutExtension(String path) {
        int i = path.lastIndexOf('.');
        return i == -1 ? path : path.substring(0, i);
    }

    public static void createDirectoriesSafe(Path path) throws IOException {
        Files.createDirectories(Files.exists(path) ? path.toRealPath() : path);
    }

    public static void copy(InputStream input, OutputStream output, byte[] buffer) throws IOException {
        if (buffer.length == 0) {
            throw new IllegalArgumentException("Copy buffer must not be empty");
        }
        int read;
        while ((read = input.read(buffer)) != -1) {
            output.write(buffer, 0, read);
        }
    }

    public static boolean contentEquals(Path first, Path second, byte[] buffer) throws IOException {
        int capacity = buffer.length / 2;
        if (capacity == 0) {
            throw new IllegalArgumentException("Comparison buffer needs space for both files");
        }
        try (InputStream left = Files.newInputStream(first); InputStream right = Files.newInputStream(second)) {
            int length;
            do {
                length = left.readNBytes(buffer, 0, capacity);
                int otherLength = right.readNBytes(buffer, capacity, capacity);
                if (length != otherLength || !Arrays.equals(buffer, 0, length, buffer, capacity, capacity + otherLength)) {
                    return false;
                }
            } while (length == capacity);
            return true;
        }
    }

    public static boolean regionEquals(Path file, long offset, byte[] expected, byte[] buffer) throws IOException {
        try (SeekableByteChannel channel = Files.newByteChannel(file)) {
            return regionEquals(channel, offset, expected, buffer);
        }
    }

    public static byte[] readRegion(SeekableByteChannel channel, long offset, int length) throws IOException {
        byte[] bytes = new byte[length];
        ByteBuffer data = ByteBuffer.wrap(bytes);
        channel.position(offset);
        while (data.hasRemaining()) {
            if (channel.read(data) < 0) {
                throw new EOFException("Incomplete file region at " + offset + " (" + length + " bytes)");
            }
        }
        return bytes;
    }

    public static boolean regionEquals(SeekableByteChannel channel, long offset, byte[] expected, byte[] buffer) throws IOException {
        if (buffer.length == 0) {
            throw new IllegalArgumentException("Comparison buffer must not be empty");
        }
        channel.position(offset);
        ByteBuffer data = ByteBuffer.wrap(buffer);
        for (int index = 0; index < expected.length;) {
            int count = Math.min(expected.length - index, buffer.length);
            data.clear().limit(count);
            while (data.hasRemaining()) {
                if (channel.read(data) < 0) {
                    return false;
                }
            }
            if (!Arrays.equals(expected, index, index + count, buffer, 0, count)) {
                return false;
            }
            index += count;
        }
        return true;
    }

    public static void deleteDirectory(Path folder) throws IOException {
        if (!Files.exists(folder)) return;
        try (Stream<Path> walk = Files.walk(folder, FileVisitOption.FOLLOW_LINKS)) {
            walk.sorted(Comparator.reverseOrder())
                    .forEach(path -> {
                        try {
                            Files.delete(path);
                        } catch (IOException ioException) {
                            throw new RuntimeException(ioException);
                        }
                    });
        }
    }

    public static List<Path> getYmlConfigsDeeply(Path configFolder) {
        if (!Files.exists(configFolder)) {
            return List.of();
        }
        try (Stream<Path> stream = Files.walk(configFolder, FileVisitOption.FOLLOW_LINKS)) {
            return stream.parallel()
                    .filter(Files::isRegularFile)
                    .filter(path -> path.toString().endsWith(".yml"))
                    .toList();
        } catch (IOException e) {
            throw new RuntimeException("Failed to traverse directory: " + configFolder, e);
        }
    }

    public static List<Path> collectOverlays(Path resourcePackFolder, Predicate<String> directoryPredicate) throws IOException {
        List<Path> folders = new ObjectArrayList<>();
        try (Stream<Path> paths = Files.list(resourcePackFolder)) {
            folders.addAll(paths
                    .filter(Files::isDirectory)
                    .filter(path -> directoryPredicate.test(path.getFileName().toString()))
                    .filter(path -> !path.getFileName().toString().equals("assets"))
                    .filter(path -> Files.exists(path.resolve("assets")))
                    .toList());
        }
        return folders;
    }

    public static List<Path> collectOverlays(Path resourcePackFolder) throws IOException {
        List<Path> folders = new ObjectArrayList<>();
        try (Stream<Path> paths = Files.list(resourcePackFolder)) {
            folders.addAll(paths
                    .filter(Files::isDirectory)
                    .filter(path -> !path.getFileName().toString().equals("assets"))
                    .filter(path -> Files.exists(path.resolve("assets")))
                    .toList());
        }
        return folders;
    }

    public static List<Path> collectNamespaces(Path assetsFolder) throws IOException {
        List<Path> folders;
        try (Stream<Path> paths = Files.list(assetsFolder)) {
            folders = new ObjectArrayList<>(paths
                    .filter(Files::isDirectory)
                    .filter(path -> Identifier.isValidNamespace(path.getFileName().toString()))
                    .toList());
        }
        return folders;
    }

    public static List<Path> getFilesDeeply(Path path) throws IOException {
        List<Path> files = new ObjectArrayList<>();
        visitFiles(path, true, (file, attrs) -> {
            if (attrs.isRegularFile()) {
                files.add(file);
            }
        });
        return files;
    }

    @FunctionalInterface
    public interface FileConsumer {
        void accept(Path file, BasicFileAttributes attrs) throws IOException;
    }

    public static void visitFiles(Path path, boolean followLinks, FileConsumer consumer) throws IOException {
        if (followLinks && File.separatorChar == '\\' && path.getFileSystem() == FileSystems.getDefault()) {
            visitWindowsFiles(path, consumer);
            return;
        }
        EnumSet<FileVisitOption> options = followLinks ? EnumSet.of(FileVisitOption.FOLLOW_LINKS) : EnumSet.noneOf(FileVisitOption.class);
        Files.walkFileTree(path, options, Integer.MAX_VALUE, new SimpleFileVisitor<>() {
            @Override
            public @NotNull FileVisitResult preVisitDirectory(@NotNull Path dir, @NotNull BasicFileAttributes attrs) {
                // Windows reports junctions as directories with the reparse-point (isOther) attribute.
                return !followLinks && (attrs.isSymbolicLink() || attrs.isOther()) ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
            }

            @Override
            public @NotNull FileVisitResult visitFile(@NotNull Path file, @NotNull BasicFileAttributes attrs) throws IOException {
                if (followLinks || !attrs.isSymbolicLink()) {
                    consumer.accept(file, attrs);
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public @NotNull FileVisitResult visitFileFailed(@NotNull Path file, @NotNull IOException failure) throws IOException {
                // A dangling junction can fail to open before preVisitDirectory is called.
                if (!followLinks) {
                    BasicFileAttributes attrs;
                    try {
                        attrs = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                    } catch (IOException ignored) {
                        throw failure;
                    }
                    if (attrs.isSymbolicLink() || (attrs.isDirectory() && attrs.isOther())) {
                        return FileVisitResult.CONTINUE;
                    }
                }
                throw failure;
            }
        });
    }

    private static void visitWindowsFiles(Path root, FileConsumer consumer) throws IOException {
        ArrayDeque<Path> ancestors = new ArrayDeque<>();
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @NotNull
            @Override
            public FileVisitResult preVisitDirectory(@NotNull Path dir, @NotNull BasicFileAttributes attrs) throws IOException {
                // Windows junctions appear as directories with the reparse-point attribute.
                if (attrs.isOther() || attrs.isSymbolicLink()) {
                    followSubtree(dir);
                    return FileVisitResult.SKIP_SUBTREE;
                }
                ancestors.push(dir);
                return FileVisitResult.CONTINUE;
            }

            @NotNull
            @Override
            public FileVisitResult postVisitDirectory(@NotNull Path dir, IOException failure) throws IOException {
                ancestors.pop();
                return super.postVisitDirectory(dir, failure);
            }

            @NotNull
            @Override
            public FileVisitResult visitFile(@NotNull Path file, @NotNull BasicFileAttributes attrs) throws IOException {
                if (attrs.isSymbolicLink() || attrs.isOther()) {
                    followSubtree(file);
                } else {
                    consumer.accept(file, attrs);
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(@NotNull Path file, @NotNull IOException failure) throws IOException {
                // A dangling junction may fail to open before preVisitDirectory.
                followSubtree(file);
                return FileVisitResult.CONTINUE;
            }

            private void followSubtree(Path link) throws IOException {
                Files.walkFileTree(link, EnumSet.of(FileVisitOption.FOLLOW_LINKS), Integer.MAX_VALUE, new SimpleFileVisitor<>() {
                    @NotNull
                    @Override
                    public FileVisitResult preVisitDirectory(@NotNull Path dir, @NotNull BasicFileAttributes attrs) throws IOException {
                        // The JDK checks ancestors inside this walk. Include directories from the outer walk.
                        for (Path ancestor : ancestors) {
                            try {
                                if (!Files.isSameFile(dir, ancestor)) {
                                    continue;
                                }
                            } catch (IOException ignored) {
                                continue;
                            }
                            throw new FileSystemLoopException(dir.toString());
                        }
                        return FileVisitResult.CONTINUE;
                    }

                    @NotNull
                    @Override
                    public FileVisitResult visitFile(@NotNull Path file, @NotNull BasicFileAttributes attrs) throws IOException {
                        consumer.accept(file, attrs);
                        return FileVisitResult.CONTINUE;
                    }
                });
            }
        });
    }

    public static void deleteEmptyParentDirectories(Path dir, Path stopPath) {
        try {
            if (Files.isDirectory(dir) && isDirectoryEmpty(dir)) {
                Files.delete(dir);
                Path parent = dir.getParent();
                if (parent != null && !parent.equals(stopPath)) {
                    deleteEmptyParentDirectories(parent, stopPath);
                }
            }
        } catch (IOException ignored) {
        }
    }

    private static boolean isDirectoryEmpty(Path dir) throws IOException {
        try (DirectoryStream<Path> dirStream = Files.newDirectoryStream(dir)) {
            return !dirStream.iterator().hasNext();
        }
    }

    public static boolean isJsonFile(Path filePath) {
        return filePath.getFileName().toString().endsWith(".json");
    }

    public static boolean isMcMetaFile(Path filePath) {
        return filePath.getFileName().toString().endsWith(".mcmeta");
    }

    public static boolean isPngFile(Path filePath) {
        return filePath.getFileName().toString().endsWith(".png");
    }

    public static boolean isOggFile(Path filePath) {
        return filePath.getFileName().toString().endsWith(".ogg");
    }
}
