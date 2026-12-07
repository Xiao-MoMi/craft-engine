package net.momirealms.craftengine.core.entity.behavior;

import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.plugin.config.ConfigValue;
import net.momirealms.craftengine.core.plugin.config.KnownResourceException;
import net.momirealms.craftengine.core.plugin.config.ResourceException;
import net.momirealms.craftengine.core.registry.BuiltInRegistries;
import net.momirealms.craftengine.core.registry.Registries;
import net.momirealms.craftengine.core.registry.WritableRegistry;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.ResourceConfigUtils;
import net.momirealms.craftengine.core.util.ResourceKey;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

public final class EntityBehaviors {

    private EntityBehaviors() {
    }

    public static EntityBehaviorType register(Key id, EntityBehaviorFactory factory) {
        EntityBehaviorType type = new EntityBehaviorType(id, Objects.requireNonNull(factory));
        ((WritableRegistry<EntityBehaviorType>) BuiltInRegistries.ENTITY_BEHAVIOR_TYPE).register(ResourceKey.create(Registries.ENTITY_BEHAVIOR_TYPE.location(), id), type);
        return type;
    }

    public static List<EntityBehaviorTemplate> parse(ConfigSection section, Path path, Consumer<ResourceException> errors) {
        List<ConfigValue> values = section.getValue("behaviors", ConfigValue::getAsValueList, List.of());
        if (values.isEmpty()) {
            return List.of();
        }
        List<EntityBehaviorTemplate> templates = new ArrayList<>(values.size());
        for (ConfigValue value : values) {
            ResourceConfigUtils.runCatching(path, value.path(), () -> {
                ConfigSection entry = value.getAsSection();
                Key id = Key.ce(entry.getNonEmptyString("type"));
                EntityBehaviorType type = BuiltInRegistries.ENTITY_BEHAVIOR_TYPE.getValue(id);
                if (type == null) {
                    throw new KnownResourceException("resource.entity.behavior.unknown_type", entry.assemblePath("type"), id.asString());
                }
                templates.add(Objects.requireNonNull(type.factory().parse(entry)));
            }, errors);
        }
        return templates;
    }
}
