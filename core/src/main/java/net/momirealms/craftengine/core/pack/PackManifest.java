package net.momirealms.craftengine.core.pack;

import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.plugin.config.yaml.StringKeyConstructor;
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

record PackManifest(PackMeta meta, boolean enabled, List<String> subpacks, List<String> disabledSubpacks) {

    static PackManifest read(PackSource source, ConfigSection section) throws IOException {
        PackMeta meta = PackMeta.read(section, source.defaultId());
        ConfigSection subpacks = section.getSection("subpacks");
        List<String> enabled = List.of();
        List<String> disabled = List.of();
        if (subpacks != null) {
            disabled = new ArrayList<>();
            enabled = new ArrayList<>();
            for (String name : subpacks.keySet()) {
                if (subpacks.getBoolean(name)) {
                    Path relative = source.path().getFileSystem().getPath(name);
                    if (name.isBlank() || name.contains("\\") || relative.getRoot() != null || relative.normalize().toString().isEmpty() || relative.startsWith("..") || !relative.equals(relative.normalize())) {
                        throw new IOException("Invalid subpack path " + name);
                    }
                    enabled.add(name);
                } else {
                    disabled.add(name);
                }
            }
        }
        return new PackManifest(meta, section.getBoolean("enable", true), enabled, List.copyOf(disabled));
    }

    Pack bind(PackSource source, Path folder) {
        return new Pack(source, folder, this);
    }

    static ConfigSection readMetadata(Path file) throws IOException {
        if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) {
            return ConfigSection.ofRoot(Map.of());
        }
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Invalid pack.yml at " + file);
        }
        try (InputStream input = Files.newInputStream(file)) {
            return readMetadata(file, input);
        }
    }

    @SuppressWarnings("unchecked")
    static ConfigSection readMetadata(Path file, InputStream input) throws IOException {
        LoadSettings settings = LoadSettings.builder().setLabel(file.toAbsolutePath().toString()).build();
        Load load = new Load(settings, new StringKeyConstructor(settings, file));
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
