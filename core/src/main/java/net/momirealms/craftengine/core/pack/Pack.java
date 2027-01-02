package net.momirealms.craftengine.core.pack;

import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.plugin.config.yaml.StringKeyConstructor;
import org.jetbrains.annotations.Nullable;
import org.snakeyaml.engine.v2.api.Load;
import org.snakeyaml.engine.v2.api.LoadSettings;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class Pack extends PackRoot {
    private final PackSource source;
    private final PackMeta meta;
    private final String id;
    private final boolean configuredEnabled;
    private final String blockedReason;
    private final List<PackRoot> subpacks;

    public Pack(Path folder, PackMeta meta, boolean enabled) {
        this(new PackSource(folder), folder, meta, enabled, List.of());
    }

    public Pack(Path folder, PackMeta meta, boolean enabled, List<String> subpacks) {
        this(new PackSource(folder), folder, meta, enabled, subpacks);
    }

    private Pack(PackSource source, Path folder, PackMeta meta, boolean enabled, List<String> subpacks) {
        super(folder);
        this.source = source;
        this.meta = meta;
        this.id = meta.id() == null ? source.defaultId() : meta.id();
        this.configuredEnabled = enabled;
        this.blockedReason = null;
        if (subpacks.isEmpty()) {
            this.subpacks = List.of();
        } else {
            Path parent = folder.resolve("subpacks");
            List<PackRoot> roots = new ArrayList<>(subpacks.size());
            for (String subpack : subpacks) {
                roots.add(new PackRoot(parent.resolve(subpack)));
            }
            this.subpacks = roots;
        }
    }

    private Pack(Pack pack, String reason) {
        super(pack);
        this.source = pack.source;
        this.meta = pack.meta;
        this.id = pack.id;
        this.configuredEnabled = pack.configuredEnabled;
        this.blockedReason = reason;
        this.subpacks = pack.subpacks;
    }

    static Pack read(PackSource source, Path folder) throws IOException {
        String defaultId = source.defaultId();
        String namespace = Identifier.isValidNamespace(defaultId) ? defaultId : "minecraft";
        ConfigSection section = readMetadata(folder.resolve("pack.yml"));
        String id = section.getString("id", defaultId);
        if (id.isBlank() || id.contains("\n") || id.contains("\r")) {
            throw new IOException("Invalid pack ID in " + source.path());
        }
        PackMeta meta = new PackMeta(
                id,
                section.getString("namespace", namespace),
                section.getStringList("dependencies"),
                section.getString("author"),
                section.getString("description"),
                section.getString("version")
        );
        ConfigSection subpacks = section.getSection("subpacks");
        List<String> enabled = List.of();
        if (subpacks != null) {
            enabled = new ArrayList<>();
            for (String name : subpacks.keySet()) {
                if (subpacks.getBoolean(name)) {
                    enabled.add(name);
                }
            }
        }
        return new Pack(source, folder, meta, section.getBoolean("enable", true), enabled);
    }

    @SuppressWarnings("unchecked")
    private static ConfigSection readMetadata(Path file) throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            return ConfigSection.ofRoot(Map.of());
        }
        LoadSettings settings = LoadSettings.builder().setLabel(file.toAbsolutePath().toString()).build();
        Load load = new Load(settings, new StringKeyConstructor(settings, file));
        try (InputStream input = Files.newInputStream(file)) {
            Object raw = load.loadFromInputStream(input);
            if (raw == null) {
                return ConfigSection.ofRoot(Map.of());
            }
            if (!(raw instanceof Map<?, ?> map)) {
                throw new IOException("Expected a mapping in " + file);
            }
            return ConfigSection.ofRoot((Map<String, Object>) map);
        }
    }

    PackSource source() {
        return this.source;
    }

    Pack blocked(String reason) {
        return new Pack(this, reason);
    }

    public String name() {
        return this.source.name();
    }

    public String id() {
        return this.id;
    }

    public List<String> dependencies() {
        return this.meta.dependencies();
    }

    public String namespace() {
        return this.meta.namespace();
    }

    public boolean configuredEnabled() {
        return this.configuredEnabled;
    }

    public boolean enabled() {
        return this.configuredEnabled && this.blockedReason == null;
    }

    @Nullable
    public String blockedReason() {
        return this.blockedReason;
    }

    public PackMeta meta() {
        return this.meta;
    }

    public int rootCount() {
        return 1 + this.subpacks.size();
    }

    /** Index zero is the pack itself, followed by enabled subpacks in configuration order. */
    public PackRoot root(int index) {
        return index == 0 ? this : this.subpacks.get(index - 1);
    }
}
