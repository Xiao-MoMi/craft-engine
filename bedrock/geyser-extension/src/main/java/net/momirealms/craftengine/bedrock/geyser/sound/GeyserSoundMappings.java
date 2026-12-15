package net.momirealms.craftengine.bedrock.geyser.sound;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.bedrock.geyser.proxy.text.AdventureKeyProxy;
import org.geysermc.geyser.registry.Registries;
import org.geysermc.geyser.registry.type.SoundMapping;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

public final class GeyserSoundMappings {
    private final Map<Object, SoundMapping> previous = new HashMap<>();
    private Map<Object, SoundMapping> installed = Map.of();

    public void install(@Nullable JsonObject data) {
        if (data == null) {
            return;
        }
        Map<Object, SoundMapping> registry = registry();
        Map<Object, SoundMapping> prepared = new LinkedHashMap<>();
        JsonObject events = data.getAsJsonObject("events");
        if (events != null) {
            for (Map.Entry<String, JsonElement> entry : events.entrySet()) {
                Object id = AdventureKeyProxy.INSTANCE.key(entry.getKey());
                prepared.put(id, new SoundMapping(entry.getValue().getAsString(), 1, 1));
            }
        }
        JsonObject aliases = data.getAsJsonObject("aliases");
        if (aliases != null) {
            for (Map.Entry<String, JsonElement> entry : aliases.entrySet()) {
                String original = entry.getValue().getAsString();
                Object source = AdventureKeyProxy.INSTANCE.key(original);
                // 别名按表内顺序引用事件或更早的别名，重装时跳过即将撤销的旧映射。
                SoundMapping mapping = prepared.get(source);
                if (mapping == null) {
                    mapping = registry.get(source);
                    if (mapping != null && this.installed.get(source) == mapping) {
                        mapping = this.previous.get(source);
                    }
                }
                prepared.put(AdventureKeyProxy.INSTANCE.key(entry.getKey()), mapping == null ? new SoundMapping(original, 1, 1) : mapping);
            }
        }
        this.uninstall();
        this.installed = prepared;
        for (Map.Entry<Object, SoundMapping> entry : prepared.entrySet()) {
            Object id = entry.getKey();
            try {
                this.previous.put(id, registry.put(id, entry.getValue()));
            } catch (RuntimeException failure) {
                throw new IllegalStateException("Failed to install sound " + id + " after " + this.previous.size() + " sound mappings", failure);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<Object, SoundMapping> registry() {
        return (Map<Object, SoundMapping>) (Map<?, SoundMapping>) Registries.SOUNDS.get();
    }

    public void uninstall() {
        if (this.installed.isEmpty()) {
            return;
        }
        Map<Object, SoundMapping> registry = registry();
        this.previous.forEach((id, original) -> {
            if (registry.get(id) == this.installed.get(id)) {
                if (original == null) {
                    registry.remove(id);
                } else {
                    registry.put(id, original);
                }
            }
        });
        this.installed = Map.of();
        this.previous.clear();
    }
}
