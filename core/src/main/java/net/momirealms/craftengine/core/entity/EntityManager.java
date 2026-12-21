package net.momirealms.craftengine.core.entity;

import net.momirealms.craftengine.core.entity.behavior.EntityController;
import net.momirealms.craftengine.core.plugin.Manageable;
import net.momirealms.craftengine.core.plugin.config.ConfigParser;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public interface EntityManager extends Manageable {

    ConfigParser[] parsers();

    List<Key> vanillaEntityIdsByTag(Key tag);

    List<Key> customEntityIdsByTag(Key tag);

    @Nullable
    EntityDefinition getDefinitionOrNull(Key entityType);

    @Nullable
    default EntityDefinition getDefinitionOrNull(Entity entity) {
        return getDefinitionOrNull(entity.id());
    }

    @Nullable
    <T extends EntityController> T getControllerOrNull(Entity entity, Class<T> type);

    void resetEntityProviders();

    Key getEntityId(Entity entity);

    default List<Key> entityIdsByTag(Key tag) {
        List<Key> entities = new ArrayList<>();
        entities.addAll(vanillaEntityIdsByTag(tag));
        entities.addAll(customEntityIdsByTag(tag));
        return entities;
    }

    @Nullable
    LivingEntityHolder getEntityHolder(UUID uuid);
}
