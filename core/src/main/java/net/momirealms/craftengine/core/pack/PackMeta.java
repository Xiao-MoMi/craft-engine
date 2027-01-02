package net.momirealms.craftengine.core.pack;

import org.jetbrains.annotations.Nullable;

import java.util.List;

public record PackMeta(
        @Nullable String id,
        String namespace,
        List<String> dependencies,
        @Nullable String author,
        @Nullable String description,
        @Nullable String version
) {
    public PackMeta {
        dependencies = List.copyOf(dependencies);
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
}
