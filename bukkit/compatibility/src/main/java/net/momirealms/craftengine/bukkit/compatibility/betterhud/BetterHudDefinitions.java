package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import kr.toxicity.hud.api.yaml.YamlObject;
import net.momirealms.craftengine.core.plugin.logger.PluginLogger;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

final class BetterHudDefinitions {
    final Map<String, YamlObject> entries = new LinkedHashMap<>();
    private final Set<String> duplicates = new HashSet<>();
    private final String type;

    BetterHudDefinitions(String type) {
        this.type = type;
    }

    void add(String name, YamlObject section) {
        if (this.entries.putIfAbsent(name, section) != null) {
            this.duplicates.add(name);
        }
    }

    boolean allowHeads(String name, PluginLogger logger) {
        if (this.duplicates.contains(name)) {
            logger.warn("Hiding BetterHud player heads on Bedrock for " + this.type + " " + name + " because multiple definitions share this name");
            return false;
        }
        return true;
    }
}
