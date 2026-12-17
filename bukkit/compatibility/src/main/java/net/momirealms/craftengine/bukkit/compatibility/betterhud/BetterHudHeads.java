package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import kr.toxicity.hud.api.BetterHud;
import kr.toxicity.hud.api.BetterHudAPI;
import kr.toxicity.hud.api.configuration.HudObject;
import kr.toxicity.hud.api.yaml.YamlElement;
import kr.toxicity.hud.api.yaml.YamlObject;
import kr.toxicity.hud.element.ImageElement;
import kr.toxicity.hud.image.NamedLoadedImage;
import kr.toxicity.hud.layout.HeadLayout;
import kr.toxicity.hud.layout.LayoutGroup;
import kr.toxicity.hud.manager.ImageManager;
import kr.toxicity.hud.manager.LayoutManager;
import net.momirealms.craftengine.core.plugin.logger.PluginLogger;
import net.momirealms.craftengine.proxy.betterhud.BetterHudProxy;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

final class BetterHudHeads {
    private final Map<String, Set<Integer>> self = new HashMap<>();
    private final Map<String, Set<Integer>> followed = new HashMap<>();
    private final PluginLogger logger;
    private final BooleanSupplier cancelled;

    private BetterHudHeads(PluginLogger logger, BooleanSupplier cancelled) {
        this.logger = logger;
        this.cancelled = cancelled;
    }

    static Set<String> imageFiles() {
        Set<String> files = new HashSet<>();
        for (ImageElement element : ImageManager.INSTANCE.getAllImage()) {
            for (NamedLoadedImage frame : element.getImage()) {
                files.add(frame.getName());
            }
        }
        return files;
    }

    static Map<String, Set<Integer>> collect(BetterHudConfig config, PluginLogger logger, BooleanSupplier cancelled) {
        if (cancelled.getAsBoolean()) {
            return Map.of();
        }
        BetterHudHeads heads = new BetterHudHeads(logger, cancelled);
        try {
            BetterHud api = BetterHudAPI.inst();
            heads.read(api.getHudManager().getAllHuds(), config.huds);
            if (cancelled.getAsBoolean()) {
                return Map.of();
            }
            heads.read(api.getPopupManager().getAllPopups(), config.popups);
        } catch (RuntimeException | LinkageError failure) {
            logger.warn("Cannot verify BetterHud player head ownership. Hiding player heads on Bedrock", failure);
            return Map.of();
        }
        if (cancelled.getAsBoolean()) {
            return Map.of();
        }
        // 同一字体和像素尺寸的头像可能共用字形。最终组件不保留跟随目标，不能将其他玩家替换为本人。
        heads.followed.forEach((font, pixels) -> {
            Set<Integer> allowed = heads.self.get(font);
            if (allowed != null) {
                allowed.removeAll(pixels);
                if (allowed.isEmpty()) {
                    heads.self.remove(font);
                }
            }
            logger.warn("Hiding BetterHud player heads on Bedrock for font " + font + " at pixel sizes " + pixels + " because at least one layer uses follow");
        });
        return heads.self;
    }

    private void read(Set<? extends HudObject> objects, BetterHudConfig.Definitions definitions) {
        for (HudObject object : objects) {
            if (this.cancelled.getAsBoolean()) {
                return;
            }
            String name = object.getName();
            if (!definitions.allowHeads(name, this.logger)) {
                continue;
            }
            String font = null;
            try {
                YamlObject definition = definitions.entries.get(name);
                if (definition == null || !(definition.get("layouts") instanceof YamlObject layouts)) {
                    throw new IllegalArgumentException("Missing layout definitions");
                }
                for (Map.Entry<String, YamlElement> entry : layouts) {
                    if (this.cancelled.getAsBoolean()) {
                        return;
                    }
                    if (!(entry.getValue() instanceof YamlObject placement)) {
                        continue;
                    }
                    String id = placement.getAsString("name", "");
                    LayoutGroup group = LayoutManager.INSTANCE.getLayout(id);
                    if (group == null) {
                        throw new IllegalArgumentException("Unknown layout " + id);
                    }
                    for (HeadLayout head : group.getHead()) {
                        if (font == null) {
                            font = BetterHudProxy.imageKey(object);
                        }
                        Map<String, Set<Integer>> target = head.getFollow() == null ? this.self : this.followed;
                        target.computeIfAbsent(font, key -> new HashSet<>()).add(head.getSource().getPixel());
                    }
                }
            } catch (RuntimeException | LinkageError failure) {
                if (font != null) {
                    this.self.remove(font);
                }
                this.logger.warn("Hiding BetterHud player heads on Bedrock for " + name + ". " + failure);
            }
        }
    }
}
