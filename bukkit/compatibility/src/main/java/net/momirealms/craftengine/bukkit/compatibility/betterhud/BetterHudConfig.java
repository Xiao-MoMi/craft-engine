package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import kr.toxicity.hud.api.BetterHudAPI;
import kr.toxicity.hud.api.yaml.YamlElement;
import kr.toxicity.hud.api.yaml.YamlObject;
import kr.toxicity.hud.manager.ConfigManagerImpl;
import kr.toxicity.hud.pack.PackType;
import kr.toxicity.hud.resource.KeyResource;
import kr.toxicity.hud.shaded.kotlin.Unit;
import kr.toxicity.hud.util.YamlsKt;
import net.momirealms.craftengine.core.pack.bedrock.hud.BetterHudCompiler;
import net.momirealms.craftengine.core.pack.bedrock.hud.BetterHudPack;
import net.momirealms.craftengine.core.plugin.logger.PluginLogger;
import net.momirealms.craftengine.core.util.CharacterUtils;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.proxy.betterhud.BetterHudProxy;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

final class BetterHudConfig {
    private static final List<String> DIRECT = List.of("huds", "layouts", "images", "texts", "compasses");
    private static final List<String> RENDERED = List.of("images", "layouts", "compasses", "huds", "popups");
    final Definitions huds = new Definitions("HUD");
    final Definitions popups = new Definitions("Popup");
    final Map<String, YamlObject> layouts = new LinkedHashMap<>();
    final Map<String, YamlObject> images = new HashMap<>();
    final Map<String, Source> texts = new HashMap<>();
    final Map<String, Source> compasses = new LinkedHashMap<>();

    static boolean mergesResources() {
        return ConfigManagerImpl.INSTANCE.getMergeWithExternalResources();
    }

    static long tickSpeed() {
        return ConfigManagerImpl.INSTANCE.getTickSpeed();
    }

    static BetterHudPack.Fonts fonts(String namespace) {
        if (ConfigManagerImpl.INSTANCE.getResourcePackObfuscation()) {
            KeyResource keys = ConfigManagerImpl.INSTANCE.getKey();
            return new BetterHudPack.Fonts(BetterHudProxy.defaultKey(keys), BetterHudProxy.spaceKey(keys));
        }
        return new BetterHudPack.Fonts(namespace + ":default", namespace + ":space");
    }

    static Set<Key> existingFonts(File directory, PluginLogger logger) {
        // 热开启兼容时可能错过上次重载。只枚举 BetterHud 已生成的文件名，避免读取贴图和字体内容。
        ConfigManagerImpl config = ConfigManagerImpl.INSTANCE;
        PackType type = config.getPackType();
        String namespace = BetterHudAPI.inst().getEncodedNamespace();
        String location = config.getBuildFolderLocation();
        try {
            if (type == PackType.ZIP) {
                File file = new File(directory.getParentFile(), location + ".zip");
                if (file.isFile()) {
                    try (ZipFile zip = new ZipFile(file)) {
                        return BetterHudCompiler.fontIds(namespace, zip.stream().map(ZipEntry::getName));
                    }
                }
            } else if (type == PackType.FOLDER) {
                Path root = new File(directory.getParentFile(), location).toPath();
                if (Files.isDirectory(root)) {
                    try (Stream<Path> files = Files.walk(root)) {
                        return BetterHudCompiler.fontIds(namespace, files.filter(Files::isRegularFile).map(path -> CharacterUtils.replaceBackslashWithSlash(root.relativize(path).toString())));
                    }
                }
            }
        } catch (IOException | UncheckedIOException failure) {
            logger.warn("Failed to read the existing BetterHud font list", failure);
        }
        return Set.of();
    }

    static void checkSettings(PluginLogger logger) {
        if (ConfigManagerImpl.INSTANCE.getDisableToBedrockPlayer()) {
            logger.warn("Set disable-to-bedrock-player to false in BetterHud/config.yml and reconnect Bedrock players so BetterHud registers them");
        }
        if (BetterHudAPI.inst().getConfigManager().getBossbarLine() > 1) {
            logger.warn("Set bossbar-line to 1 in BetterHud/config.yml to avoid blank spacer bars on Bedrock");
        }
    }

    static BetterHudConfig read(File directory, boolean rendered, BooleanSupplier cancelled) {
        BetterHudConfig config = new BetterHudConfig();
        List<String> paths = rendered ? RENDERED : DIRECT;
        File[] packs = new File(directory, "packs").listFiles();
        if (packs != null) {
            Arrays.sort(packs, Comparator.comparing(File::getName));
            for (File pack : packs) {
                if (cancelled.getAsBoolean()) {
                    return config;
                }
                if (!pack.getName().startsWith("-") && pack.isDirectory()) {
                    config.readPack(pack, paths, cancelled);
                }
            }
        }
        config.readPack(directory, paths, cancelled);
        return config;
    }

    private void readPack(File root, List<String> paths, BooleanSupplier cancelled) {
        File assets = new File(root, "assets");
        for (String path : paths) {
            if (cancelled.getAsBoolean()) {
                return;
            }
            File directory = new File(root, path);
            if (!directory.isDirectory()) {
                continue;
            }
            // 同一目录内重名条目取首个。跨包时图片和罗盘可由后加载的包覆盖，其他定义保留首个。
            Definitions definitions = switch (path) {
                case "huds" -> this.huds;
                case "popups" -> this.popups;
                default -> null;
            };
            Map<String, YamlObject> entries = definitions == null ? new LinkedHashMap<>() : definitions.entries;
            YamlsKt.forEachAllYaml(directory, BetterHudAPI.inst().bootstrap().consoleSource(), (file, name, section) -> {
                if (entries.putIfAbsent(name, section) != null && definitions != null) {
                    definitions.duplicates.add(name);
                }
                return Unit.INSTANCE;
            });
            switch (path) {
                case "layouts" -> entries.forEach(this.layouts::putIfAbsent);
                case "texts" -> entries.forEach((name, section) -> this.texts.putIfAbsent(name, new Source(section, assets)));
                case "images" -> this.images.putAll(entries);
                case "compasses" -> entries.forEach((name, section) -> this.compasses.put(name, new Source(section, assets)));
            }
        }
    }

    static final class Definitions {
        final Map<String, YamlObject> entries = new LinkedHashMap<>();
        private final Set<String> duplicates = new HashSet<>();
        private Map<String, List<String>> loaded;
        private final String type;

        private Definitions(String type) {
            this.type = type;
        }

        Map<String, List<String>> layoutNames() {
            Map<String, List<String>> names = new HashMap<>();
            this.entries.forEach((name, section) -> {
                if (!this.duplicates.contains(name)) {
                    names.put(name, layoutNames(section));
                }
            });
            return names;
        }

        private static List<String> layoutNames(YamlObject section) {
            if (!(section.get("layouts") instanceof YamlObject layouts)) {
                return List.of();
            }
            List<String> names = new ArrayList<>();
            for (Map.Entry<String, YamlElement> entry : layouts) {
                if (entry.getValue() instanceof YamlObject placement) {
                    names.add(placement.getAsString("name", ""));
                }
            }
            return names;
        }

        void verifyAgainst(Map<String, List<String>> loaded) {
            this.loaded = loaded;
        }

        boolean allowHeads(String name, PluginLogger logger) {
            if (this.duplicates.contains(name)) {
                logger.warn("Hiding BetterHud player heads on Bedrock for " + this.type + " " + name + " because multiple definitions share this name");
                return false;
            }
            if (this.loaded != null && (!this.entries.containsKey(name) || !layoutNames(this.entries.get(name)).equals(this.loaded.get(name)))) {
                logger.warn("Hiding BetterHud player heads on Bedrock for " + name + " because its layout references changed. Reload BetterHud");
                return false;
            }
            return true;
        }
    }

    record Source(YamlObject section, File assets) {
    }
}
