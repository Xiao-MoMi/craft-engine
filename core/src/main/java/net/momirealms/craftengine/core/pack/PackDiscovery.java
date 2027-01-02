package net.momirealms.craftengine.core.pack;

import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;

final class PackDiscovery extends SimpleFileVisitor<Path> {
    private final List<Candidate> candidates = new ArrayList<>();
    private final List<PackEntry> skipped = new ArrayList<>();
    private final List<PackDiagnostic> diagnostics = new ArrayList<>();
    private final Path resources;
    private final PackArchiveCache archives;
    private Path root;
    private String owner;

    PackDiscovery(Path resources, PackArchiveCache archives) {
        this.resources = resources.toAbsolutePath().normalize();
        this.archives = archives;
    }

    PackRegistry scan(Map<Path, @Nullable String> external, PackEnvironment environment) throws IOException {
        this.root = this.resources;
        // Only the configured root may itself be a link. Never follow links between groups.
        try (DirectoryStream<Path> children = Files.newDirectoryStream(this.resources)) {
            for (Path child : children) {
                Files.walkFileTree(child, this);
            }
        }
        for (Map.Entry<Path, @Nullable String> registration : external.entrySet()) {
            this.root = registration.getKey();
            this.owner = registration.getValue();
            if (this.root.getFileName() == null) {
                this.skip(new PackSource(this.root, PackSourceType.EXTERNAL_DIRECTORY, this.owner), PackStatus.INVALID,
                        PackDiagnostic.error(this.root.toString(), this.root, "resource.pack.invalid_root"));
                continue;
            }
            if (!this.root.equals(this.resources)) {
                Files.walkFileTree(this.root, this);
            }
        }
        Map<String, Pack> selected = this.select();
        Map<String, Pack> ordered = PackDependencies.resolve(selected, environment, this.diagnostics::add);
        return new PackRegistry(ordered, this.skipped, this.diagnostics);
    }

    @Override
    public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
        if (attrs.isOther() || !PackSource.isValidName(dir.getFileName().toString())) {
            return FileVisitResult.SKIP_SUBTREE;
        }
        if (PackSource.isPackDirectory(dir)) {
            this.add(dir, attrs);
            return FileVisitResult.SKIP_SUBTREE;
        }
        return FileVisitResult.CONTINUE;
    }

    @Override
    public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
        String name = file.getFileName().toString();
        if (attrs.isRegularFile() && PackSource.isZipName(name) && PackSource.isValidName(name)) {
            this.add(file, attrs);
        } else if (file.equals(this.root) && !name.startsWith(".")) {
            this.skip(new PackSource(file, PackSourceType.EXTERNAL_DIRECTORY, this.owner), PackStatus.INVALID,
                    PackDiagnostic.error(name, file, "resource.pack.invalid_root"));
        }
        return FileVisitResult.CONTINUE;
    }

    @Override
    public FileVisitResult visitFileFailed(Path file, IOException failure) {
        String name = file.getFileName().toString();
        if (!name.startsWith(".")) {
            PackSourceType type = PackSourceType.of(!this.root.equals(this.resources), PackSource.isZipName(name));
            PackSource source = new PackSource(file, type, this.owner);
            this.skip(source, PackStatus.INVALID, PackDiagnostic.error(source.defaultId(), file, "resource.pack.read_failed", failure.toString()));
        }
        return FileVisitResult.CONTINUE;
    }

    private void add(Path path, BasicFileAttributes attributes) {
        int depth = path.getNameCount() - this.root.getNameCount();
        PackSourceType type = PackSourceType.of(!this.root.equals(this.resources), attributes.isRegularFile());
        this.candidates.add(new Candidate(new PackSource(path, type, this.owner), depth, attributes));
    }

    private Map<String, Pack> select() {
        this.candidates.sort(Candidate.ORDER);
        Map<String, Pack> selected = new LinkedHashMap<>();
        Set<Path> seen = new HashSet<>();
        for (Candidate candidate : this.candidates) {
            PackSource source = candidate.source;
            if (!seen.add(source.path())) {
                continue;
            }
            boolean archive = source.type().archive();
            String id = source.defaultId();
            try {
                Pack pack = archive ? this.archives.find(source, candidate.attributes) : null;
                PackManifest manifest = null;
                if (pack == null) {
                    ConfigSection section = archive ? source.archiveMetadata() : PackManifest.readMetadata(source.path().resolve("pack.yml"));
                    id = section.getString("id", id);
                    manifest = PackManifest.read(source, section);
                } else {
                    id = pack.id();
                }
                Pack previous = selected.get(id);
                if (previous != null) {
                    PackDiagnostic issue = PackDiagnostic.warning(id, source.path(), "resource.pack.conflict", previous.source().path().toString());
                    this.skip(source, PackStatus.CONFLICTED, issue);
                    continue;
                }
                // A manifest can change the ID. Extract only the first valid ZIP claiming that ID.
                if (pack == null) {
                    pack = archive ? this.archives.open(source, candidate.attributes, this.resources, manifest) : manifest.bind(source, source.path());
                }
                selected.put(id, pack);
            } catch (IOException | RuntimeException e) {
                String detail = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                this.skip(source, PackStatus.INVALID, PackDiagnostic.error(id, source.path(), "resource.pack.read_failed", detail));
            }
        }
        return selected;
    }

    private void skip(PackSource source, PackStatus status, PackDiagnostic reason) {
        this.skipped.add(new PackEntry(source, status, null, reason));
        this.diagnostics.add(reason);
    }

    private record Candidate(PackSource source, int depth, BasicFileAttributes attributes) {
        private static final Comparator<Candidate> ORDER = Comparator.comparing((Candidate candidate) -> candidate.source.type().external())
                .thenComparingInt(Candidate::depth)
                .thenComparing(candidate -> candidate.source.type().archive())
                .thenComparing(candidate -> candidate.source.path().toString());
    }
}
