package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import kr.toxicity.hud.api.BetterHudAPI;
import kr.toxicity.hud.api.yaml.YamlObject;
import kr.toxicity.hud.manager.ConfigManagerImpl;
import kr.toxicity.hud.resource.KeyResource;
import kr.toxicity.hud.shaded.kotlin.Unit;
import kr.toxicity.hud.util.YamlsKt;
import net.momirealms.craftengine.core.pack.bedrock.hud.BetterHudPack;
import net.momirealms.craftengine.core.plugin.logger.PluginLogger;
import net.momirealms.craftengine.proxy.betterhud.BetterHudProxy;

import java.io.File;
import java.util.*;
import java.util.function.BiConsumer;

final class BetterHudConfig {
    final BetterHudDefinitions huds = new BetterHudDefinitions("HUD");
    final BetterHudDefinitions popups = new BetterHudDefinitions("Popup");
    final Map<String, YamlObject> layouts = new LinkedHashMap<>();
    final Map<String, YamlObject> images = new HashMap<>();
    final Map<String, Source> texts = new HashMap<>();
    final Map<String, Source> compasses = new LinkedHashMap<>();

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

    static void checkSettings(PluginLogger logger) {
        if (ConfigManagerImpl.INSTANCE.getDisableToBedrockPlayer()) {
            logger.warn("Set disable-to-bedrock-player to false in BetterHud/config.yml and reconnect Bedrock players so BetterHud registers them");
        }
        if (BetterHudAPI.inst().getConfigManager().getBossbarLine() > 1) {
            logger.warn("Set bossbar-line to 1 in BetterHud/config.yml to avoid blank spacer bars on Bedrock");
        }
    }

    static BetterHudConfig read(File directory, boolean rendered) {
        BetterHudConfig config = new BetterHudConfig();
        File[] packs = new File(directory, "packs").listFiles();
        if (packs != null) {
            Arrays.sort(packs, Comparator.comparing(File::getName));
            for (File pack : packs) {
                if (!pack.getName().startsWith("-") && pack.isDirectory()) {
                    config.readPack(pack, rendered);
                }
            }
        }
        config.readPack(directory, rendered);
        return config;
    }

    private void readPack(File root, boolean rendered) {
        File assets = new File(root, "assets");
        readEntries(new File(root, "huds"), this.huds::add);
        readEntries(new File(root, "layouts"), this.layouts::putIfAbsent);
        if (rendered) {
            readEntries(new File(root, "popups"), this.popups::add);
        } else {
            readEntries(new File(root, "texts"), (name, section) -> this.texts.putIfAbsent(name, new Source(section, assets)));
        }
        // 同一目录内重名条目取首个。跨包时图片和罗盘可由后加载的包覆盖。
        this.images.putAll(readOverrides(new File(root, "images")));
        readOverrides(new File(root, "compasses")).forEach((name, section) -> this.compasses.put(name, new Source(section, assets)));
    }

    private static Map<String, YamlObject> readOverrides(File directory) {
        Map<String, YamlObject> entries = new LinkedHashMap<>();
        readEntries(directory, entries::putIfAbsent);
        return entries;
    }

    private static void readEntries(File directory, BiConsumer<String, YamlObject> consumer) {
        if (!directory.isDirectory()) {
            return;
        }
        YamlsKt.forEachAllYaml(directory, BetterHudAPI.inst().bootstrap().consoleSource(), (file, name, section) -> {
            consumer.accept(name, section);
            return Unit.INSTANCE;
        });
    }

    record Source(YamlObject section, File assets) {
    }
}
