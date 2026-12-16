package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import kr.toxicity.hud.api.BetterHud;
import kr.toxicity.hud.api.BetterHudAPI;
import kr.toxicity.hud.api.yaml.YamlObject;
import kr.toxicity.hud.manager.ConfigManagerImpl;
import kr.toxicity.hud.pack.PackType;
import kr.toxicity.hud.shaded.kotlin.Unit;
import kr.toxicity.hud.util.FilesKt;
import kr.toxicity.hud.util.YamlsKt;
import net.momirealms.craftengine.core.pack.bedrock.hud.BetterHudCompiler;
import net.momirealms.craftengine.core.plugin.logger.PluginLogger;
import net.momirealms.craftengine.core.util.CharacterUtils;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.proxy.betterhud.BetterHudProxy;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

final class BetterHudConfig {
    private static final List<String> DIRECT = List.of("huds", "layouts", "images", "texts", "compasses");
    private static final List<String> RENDERED = List.of("images", "layouts", "compasses");
    final Map<String, YamlObject> huds = new LinkedHashMap<>();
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

    static String defaultFont(BetterHud api, String namespace) {
        if (ConfigManagerImpl.INSTANCE.getResourcePackObfuscation()) {
            return BetterHudProxy.defaultKey(BetterHud.class, api);
        }
        return namespace + ":default";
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
        ConfigManagerImpl settings = ConfigManagerImpl.INSTANCE;
        if (settings.getDisableToBedrockPlayer()) {
            logger.warn("Set disable-to-bedrock-player to false in BetterHud/config.yml and reconnect Bedrock players so BetterHud registers them");
        }
        if (settings.getBossbarLine() > 1) {
            logger.warn("Set bossbar-line to 1 in BetterHud/config.yml to avoid blank spacer bars on Bedrock");
        }
    }

    static BetterHudConfig read(File directory, boolean rendered, BooleanSupplier cancelled) {
        BetterHudConfig config = new BetterHudConfig();
        List<String> paths = rendered ? RENDERED : DIRECT;
        FilesKt.forEach(new File(directory, "packs"), pack -> {
            if (!cancelled.getAsBoolean() && pack.isDirectory() && !pack.getName().startsWith("-")) {
                config.readPack(pack, paths, cancelled);
            }
            return Unit.INSTANCE;
        });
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
            Map<String, YamlObject> entries = new LinkedHashMap<>();
            YamlsKt.forEachAllYaml(directory, BetterHudAPI.inst().bootstrap().consoleSource(), (file, name, section) -> {
                entries.putIfAbsent(name, section);
                return Unit.INSTANCE;
            });
            switch (path) {
                case "huds" -> entries.forEach(this.huds::putIfAbsent);
                case "layouts" -> entries.forEach(this.layouts::putIfAbsent);
                case "texts" -> entries.forEach((name, section) -> this.texts.putIfAbsent(name, new Source(section, assets)));
                case "images" -> this.images.putAll(entries);
                case "compasses" -> entries.forEach((name, section) -> this.compasses.put(name, new Source(section, assets)));
            }
        }
    }

    record Source(YamlObject section, File assets) {
    }
}
