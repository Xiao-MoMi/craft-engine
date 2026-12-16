package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import kr.toxicity.hud.api.BetterHudAPI;
import kr.toxicity.hud.api.yaml.YamlElement;
import kr.toxicity.hud.api.yaml.YamlObject;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.momirealms.craftengine.core.plugin.logger.PluginLogger;

import java.io.File;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

final class BetterHudTints {
    private final Set<Integer> colors = new LinkedHashSet<>();

    static Set<Integer> collect(File directory, PluginLogger logger, BooleanSupplier cancelled) {
        BetterHudTints tints = new BetterHudTints();
        BetterHudConfig resources = BetterHudConfig.read(directory, true, cancelled);
        resources.layouts.forEach((name, layout) -> {
            if (cancelled.getAsBoolean()) {
                return;
            }
            try {
                if (layout.get("images") instanceof YamlObject layers) {
                    for (Map.Entry<String, YamlElement> entry : layers) {
                        if (entry.getValue() instanceof YamlObject layer) {
                            tints.image(layer, layout, resources.images);
                        }
                    }
                }
            } catch (RuntimeException | LinkageError failure) {
                logger.warn("Failed to read BetterHud image colors for layout " + name, failure);
            }
        });
        resources.compasses.forEach((name, source) -> {
            if (cancelled.getAsBoolean()) {
                return;
            }
            try {
                if (BetterHudAPI.inst().getCompassManager().getCompass(name) != null) {
                    YamlObject config = source.section();
                    for (int color : BetterHudCompassImages.colors(config, BetterHudCompass.length(config))) {
                        tints.colors.add(color);
                    }
                }
            } catch (RuntimeException | LinkageError failure) {
                logger.warn("Failed to read BetterHud compass colors for " + name, failure);
            }
        });
        tints.colors.remove(0xffffff);
        return tints.colors.isEmpty() ? Set.of() : Collections.unmodifiableSet(tints.colors);
    }

    private void image(YamlObject layer, YamlObject layout, Map<String, YamlObject> images) {
        int base = color(layer.getAsString("color", "white"));
        this.colors.add(base);
        YamlObject image = images.get(layer.getAsString("name", ""));
        if (image != null && image.get("setting") instanceof YamlObject setting) {
            this.overrides(setting, base);
        }
        this.overrides(layer, base);
        this.overrides(layout, base);
    }

    private void overrides(YamlObject section, int base) {
        if (section.get("color-overrides") instanceof YamlObject rules) {
            for (Map.Entry<String, YamlElement> entry : rules) {
                if (entry.getValue() instanceof YamlObject rule) {
                    int tint = color(rule.getAsString("color", "white"));
                    this.colors.add(tint);
                    // 上游先除以 255 再相乘，保留浮点截断后的精确 RGB 以匹配实际组件。
                    int product = 0;
                    for (int shift = 0; shift <= 16; shift += 8) {
                        product |= (int) (((base >>> shift) & 255) / 255.0 * ((tint >>> shift) & 255)) << shift;
                    }
                    this.colors.add(product);
                }
            }
        }
    }

    static int color(String raw) {
        TextColor color = raw.startsWith("#") ? TextColor.fromHexString(raw) : NamedTextColor.NAMES.value(raw);
        return color == null ? 0xffffff : color.value();
    }
}
