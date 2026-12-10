package net.momirealms.craftengine.bedrock.geyser.sound;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.bedrock.geyser.proxy.text.AdventureKeyProxy;
import org.geysermc.geyser.registry.Registries;
import org.geysermc.geyser.registry.type.SoundMapping;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

public final class GeyserSoundMappings {
    private final Map<Object, SoundMapping> previous = new HashMap<>();
    private final Map<Object, SoundMapping> installed = new HashMap<>();

    public void install(@Nullable JsonObject data) {
        if (data == null) {
            return;
        }
        this.uninstall();
        Map<Object, SoundMapping> registry = registry();
        JsonObject events = data.getAsJsonObject("events");
        if (events != null) {
            for (Map.Entry<String, JsonElement> entry : events.entrySet()) {
                Object id = AdventureKeyProxy.INSTANCE.key(entry.getKey());
                this.add(registry, id, new SoundMapping(entry.getValue().getAsString(), 1, 1));
            }
        }
        JsonObject aliases = data.getAsJsonObject("aliases");
        if (aliases != null) {
            for (Map.Entry<String, JsonElement> entry : aliases.entrySet()) {
                String original = entry.getValue().getAsString();
                SoundMapping mapping = registry.get(AdventureKeyProxy.INSTANCE.key(original));
                this.add(registry, AdventureKeyProxy.INSTANCE.key(entry.getKey()), mapping == null ? new SoundMapping(original, 1, 1) : mapping);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<Object, SoundMapping> registry() {
        return (Map<Object, SoundMapping>) (Map<?, SoundMapping>) Registries.SOUNDS.get();
    }

    private void add(Map<Object, SoundMapping> registry, Object id, SoundMapping mapping) {
        SoundMapping replaced = registry.put(id, mapping);
        if (!this.installed.containsKey(id) || this.installed.get(id) != replaced) {
            this.previous.put(id, replaced);
        }
        this.installed.put(id, mapping);
    }

    public void uninstall() {
        if (this.installed.isEmpty()) {
            return;
        }
        Map<Object, SoundMapping> registry = registry();
        this.installed.forEach((id, mapping) -> {
            if (registry.get(id) == mapping) {
                SoundMapping original = this.previous.get(id);
                if (original == null) {
                    registry.remove(id);
                } else {
                    registry.put(id, original);
                }
            }
        });
        this.installed.clear();
        this.previous.clear();
    }
}
