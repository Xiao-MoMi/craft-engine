package net.momirealms.craftengine.core.pack;

import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.MalformedJsonException;
import net.momirealms.craftengine.core.pack.conflict.PathContext;
import net.momirealms.craftengine.core.pack.conflict.resolution.ConditionalResolution;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.config.ConfigParser;
import net.momirealms.craftengine.core.plugin.config.IdConfigParser;
import net.momirealms.craftengine.core.plugin.config.yaml.DoubleSensitiveSchema;
import net.momirealms.craftengine.core.plugin.config.yaml.StringKeyConstructor;
import net.momirealms.craftengine.core.util.CharacterUtils;
import net.momirealms.craftengine.core.util.FileUtils;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.Key;
import org.snakeyaml.engine.v2.api.Load;
import org.snakeyaml.engine.v2.api.LoadSettings;
import org.snakeyaml.engine.v2.exceptions.Mark;
import org.snakeyaml.engine.v2.exceptions.MarkedYamlEngineException;

import java.io.EOFException;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;

final class PackPreflight {
    private final Map<String, ConfigParser> parsers;
    private final Consumer<PackDiagnostic> report;
    private final Map<IdConfigParser, Map<Key, Path>> definitions = new IdentityHashMap<>();
    private final Map<String, Path> assets = new HashMap<>();

    private PackPreflight(Map<String, ConfigParser> parsers, Consumer<PackDiagnostic> report) {
        this.parsers = parsers;
        this.report = report;
    }

    static void check(Collection<Pack> packs, Map<String, ConfigParser> parsers, Consumer<PackDiagnostic> report) throws IOException {
        PackPreflight check = new PackPreflight(parsers, report);
        for (Pack pack : packs) {
            for (int i = 0; i < pack.rootCount(); i++) {
                PackRoot root = pack.root(i);
                if (i > 0 && !check.validSubpack(pack, root.folder())) {
                    continue;
                }
                check.scan(pack, root.configurationFolder(), true);
                check.scan(pack, root.resourcePackFolder(), false);
            }
        }
    }

    private boolean validSubpack(Pack pack, Path folder) {
        try {
            if (Files.isDirectory(folder)) {
                Path parent = pack.folder().toRealPath().resolve("subpacks");
                Path real = folder.toRealPath();
                if (!real.equals(parent) && real.startsWith(parent)) {
                    return true;
                }
            }
            this.report.accept(PackDiagnostic.error(pack.id(), location(pack, folder), "resource.pack.invalid_subpack"));
        } catch (IOException e) {
            this.readFailed(pack, folder, e);
        }
        return false;
    }

    private void scan(Pack pack, Path folder, boolean configuration) {
        if (!Files.isDirectory(folder)) {
            return;
        }
        boolean followLinks = configuration || (Config.instance() != null && Config.followResourcePackLinks());
        try {
            FileUtils.visitFiles(folder, followLinks, (file, attributes) -> {
                if (!attributes.isRegularFile()) {
                    return;
                }
                String extension = FileUtils.getExtension(file);
                if (!configuration && !this.includeAsset(pack, folder, file, extension)) {
                    return;
                }
                switch (extension.toLowerCase(Locale.ROOT)) {
                    case "yml", "yaml" -> {
                        if (configuration) {
                            this.checkFile(pack, file, true, true);
                        }
                    }
                    case "json" -> this.checkFile(pack, file, configuration, false);
                    case "mcmeta" -> {
                        if (!configuration) {
                            this.checkFile(pack, file, false, false);
                        }
                    }
                }
            });
        } catch (IOException e) {
            this.readFailed(pack, folder, e);
        }
    }

    private boolean includeAsset(Pack pack, Path folder, Path file, String extension) {
        Path relative = folder.relativize(file);
        String name = CharacterUtils.replaceBackslashWithSlash(relative.toString());
        if (Config.instance() != null && (Config.excludeFileExtensions().contains(extension) || Config.isFileExcluded(name))) {
            return false;
        }
        if (pack.enabled()) {
            Path current = location(pack, file);
            Path previous = this.assets.putIfAbsent(name, current);
            if (previous != null && !hasResolution(relative)) {
                this.report.accept(PackDiagnostic.warning(pack.id(), current, "resource.pack.asset_conflict", previous.toString()));
            }
        }
        return true;
    }

    private static boolean hasResolution(Path relative) {
        if (Config.instance() != null) {
            PathContext context = PathContext.of(relative);
            for (ConditionalResolution resolution : Config.resolutions()) {
                if (resolution.matcher().test(context)) {
                    return true;
                }
            }
        }
        return false;
    }

    private void checkFile(Pack pack, Path file, boolean configuration, boolean yaml) {
        Path path = location(pack, file);
        try (Reader input = Files.newBufferedReader(file)) {
            Object root;
            if (yaml) {
                // Use CE's conditional keys and scalar rules without its tab repair or live warning logger.
                LoadSettings settings = LoadSettings.builder().setSchema(DoubleSensitiveSchema.INSTANCE).setLabel(path.toString()).build();
                root = new Load(settings, new StringKeyConstructor(settings, null)).loadFromReader(input);
                if (root == null) {
                    return;
                }
            } else {
                JsonReader json = new JsonReader(input);
                json.setStrictness(Strictness.STRICT);
                if (configuration) {
                    root = GsonHelper.get().fromJson(json, Object.class);
                } else {
                    json.skipValue();
                    root = null;
                }
                if (json.peek() != JsonToken.END_DOCUMENT) {
                    throw new MalformedJsonException(json.getPath());
                }
            }
            if (configuration) {
                if (!(root instanceof Map<?, ?> sections)) {
                    this.report.accept(PackDiagnostic.error(pack.id(), path, "resource.pack.invalid_config_root"));
                } else if (pack.enabled()) {
                    this.checkDefinitions(pack, path, sections);
                }
            }
        } catch (EOFException | MalformedJsonException | RuntimeException e) {
            this.report.accept(PackDiagnostic.error(pack.id(), path, "resource.pack.syntax_error", yaml ? "YAML" : "JSON", detail(e)));
        } catch (IOException e) {
            this.readFailed(pack, file, e);
        }
    }

    private void checkDefinitions(Pack pack, Path path, Map<?, ?> sections) {
        for (Map.Entry<?, ?> entry : sections.entrySet()) {
            if (!(entry.getValue() instanceof Map<?, ?> values)) {
                continue;
            }
            String section = entry.getKey().toString();
            int suffix = section.indexOf('#');
            String name = suffix < 0 ? section : section.substring(0, suffix);
            if (!(this.parsers.get(name) instanceof IdConfigParser parser) || !parser.checksDuplicateIds()) {
                continue;
            }
            // Aliases share one parser. Keep its live search index and parsing queues untouched.
            Map<Key, Path> ids = this.definitions.computeIfAbsent(parser, ignored -> new HashMap<>());
            for (Object raw : values.keySet()) {
                Key id = Key.withDefaultNamespace(raw.toString(), pack.namespace());
                Path previous = ids.putIfAbsent(id, path);
                if (previous != null) {
                    this.report.accept(PackDiagnostic.error(
                            pack.id(),
                            path,
                            "resource.pack.duplicate_resource_id",
                            name,
                            id.asString(),
                            previous.toString()
                    ));
                }
            }
        }
    }

    private void readFailed(Pack pack, Path file, IOException failure) {
        this.report.accept(PackDiagnostic.error(pack.id(), location(pack, file), "resource.pack.read_failed", detail(failure)));
    }

    private static Path location(Pack pack, Path path) {
        Path source = pack.source().path();
        return source.equals(pack.folder()) ? path : source.resolve(pack.folder().relativize(path).toString());
    }

    private static String detail(Exception failure) {
        if (failure instanceof MarkedYamlEngineException yaml && yaml.getProblemMark().isPresent()) {
            Mark mark = yaml.getProblemMark().get();
            return (mark.getLine() + 1) + ":" + (mark.getColumn() + 1) + " " + yaml.getProblem();
        }
        String message = failure.getMessage();
        if (message == null || message.isBlank()) {
            return failure.getClass().getSimpleName();
        }
        int newline = message.indexOf('\n');
        return newline < 0 ? message : message.substring(0, newline);
    }
}
