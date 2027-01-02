package net.momirealms.craftengine.core.pack;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

final class PackDiscovery extends SimpleFileVisitor<Path> {
    private final List<Candidate> candidates = new ArrayList<>();
    private final Consumer<String> warn;
    private final Path resources;
    private Path root;

    PackDiscovery(Path resources, Consumer<String> warn) {
        this.resources = resources;
        this.warn = warn;
    }

    Map<String, Pack> scan(Collection<Path> external, Loader loader) throws IOException {
        this.root = this.resources;
        // Only the configured root may itself be a link. Never follow links between groups.
        try (DirectoryStream<Path> children = Files.newDirectoryStream(this.resources)) {
            for (Path child : children) {
                Files.walkFileTree(child, this);
            }
        }
        for (Path path : external) {
            if (path.getFileName() == null) {
                this.warn.accept("Skipping invalid external pack " + path);
                continue;
            }
            this.root = path;
            Files.walkFileTree(path, this);
        }
        return this.select(loader);
    }

    @Override
    public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
        if (attrs.isOther()) {
            return FileVisitResult.SKIP_SUBTREE;
        }
        if (!PackSource.isValidName(dir.getFileName().toString())) {
            return FileVisitResult.SKIP_SUBTREE;
        }
        if (PackSource.isPackDirectory(dir)) {
            this.add(dir, false);
            // Assets, scripts and subpacks below this point belong to the enclosing pack.
            return FileVisitResult.SKIP_SUBTREE;
        }
        return FileVisitResult.CONTINUE;
    }

    @Override
    public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
        String name = file.getFileName().toString();
        if (attrs.isRegularFile() && PackSource.isZipName(name) && PackSource.isValidName(name)) {
            this.add(file, true);
        } else if (file.equals(this.root) && !name.startsWith(".")) {
            this.warn.accept("Skipping invalid pack source " + file);
        }
        return FileVisitResult.CONTINUE;
    }

    @Override
    public FileVisitResult visitFileFailed(Path file, IOException failure) {
        this.warn.accept("Skipping unreadable pack path " + file + ": " + failure.getMessage());
        return FileVisitResult.CONTINUE;
    }

    private void add(Path path, boolean archive) {
        int depth = path.getNameCount() - this.root.getNameCount();
        this.candidates.add(new Candidate(new PackSource(path), !this.root.equals(this.resources), depth, archive));
    }

    private Map<String, Pack> select(Loader loader) {
        this.candidates.sort(Candidate.ORDER);
        Map<String, Pack> selected = new LinkedHashMap<>();
        for (Candidate candidate : this.candidates) {
            PackSource source = candidate.source;
            Pack pack;
            try {
                pack = loader.load(source, candidate.archive);
            } catch (IOException | RuntimeException e) {
                this.warn.accept("Skipping invalid resource pack " + source.path() + ": " + e.getMessage());
                continue;
            }
            // Only the resolved ID is unique. Different groups may use the same physical folder name.
            Pack previous = selected.putIfAbsent(pack.id(), pack);
            if (previous != null && !previous.source().path().toAbsolutePath().normalize().equals(source.path().toAbsolutePath().normalize())) {
                String reason = candidate.external ? "Skipping external pack " : "Skipping pack ";
                this.warn.accept(reason + source.path() + " (id=" + pack.id() + "): " + previous.source().path() + " takes precedence");
            }
        }
        return selected;
    }

    @FunctionalInterface
    interface Loader {
        Pack load(PackSource source, boolean archive) throws IOException;
    }

    private record Candidate(PackSource source, boolean external, int depth, boolean archive) {
        private static final Comparator<Candidate> ORDER = Comparator.comparing(Candidate::external)
                .thenComparingInt(Candidate::depth)
                .thenComparing(Candidate::archive)
                .thenComparing(candidate -> candidate.source.path().toString());
    }
}
