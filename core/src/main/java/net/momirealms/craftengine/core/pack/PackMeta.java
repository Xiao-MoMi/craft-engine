package net.momirealms.craftengine.core.pack;

import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

public record PackMeta(
        @Nullable String id,
        String namespace,
        List<String> dependencies,
        @Nullable String author,
        @Nullable String description,
        @Nullable String version,
        List<String> softDependencies,
        List<String> loadAfter,
        List<String> loadBefore,
        PackRequirements requirements
) {
    public PackMeta {
        dependencies = dependencies.size() > 1 ? List.copyOf(new LinkedHashSet<>(dependencies)) : List.copyOf(dependencies);
        softDependencies = List.copyOf(softDependencies);
        loadAfter = List.copyOf(loadAfter);
        loadBefore = List.copyOf(loadBefore);
    }

    public PackMeta(
            String id,
            String namespace,
            List<String> dependencies,
            String author,
            String description,
            String version
    ) {
        this(
                id,
                namespace,
                dependencies,
                author,
                description,
                version,
                List.of(),
                List.of(),
                List.of(),
                PackRequirements.NONE
        );
    }

    public PackMeta(String author, String description, String version, String namespace) {
        this(
                null,
                namespace,
                List.of(),
                author,
                description,
                version
        );
    }

    boolean hasRequirements() {
        return !this.dependencies.isEmpty()
                || !this.softDependencies.isEmpty()
                || !this.loadBefore.isEmpty()
                || !this.loadAfter.isEmpty()
                || this.requirements != PackRequirements.NONE;
    }

    static PackMeta read(ConfigSection section, String defaultId) {
        Object rawId = section.get("id");
        String id = rawId == null ? defaultId : rawId.toString();
        if (rawId instanceof Map<?, ?> || rawId instanceof List<?> || id.isBlank() || id.contains("\n") || id.contains("\r")) {
            throw new IllegalArgumentException("Invalid pack ID");
        }
        String namespace = Identifier.isValidNamespace(defaultId) ? defaultId : "minecraft";
        PackRequirements requirements = PackRequirements.read(section);
        List<String> dependencies = section.get("dependencies") instanceof Map<?, ?>
                ? List.copyOf(requirements.dependencyVersions().keySet())
                : PackRequirements.names(section, "dependencies");
        return new PackMeta(
                id,
                section.getString("namespace", namespace),
                dependencies,
                section.getString("author"),
                section.getString("description"),
                section.getString("version"),
                PackRequirements.names(section, "soft-dependencies"),
                PackRequirements.names(section, "load-after"),
                PackRequirements.names(section, "load-before"),
                requirements
        );
    }
}
