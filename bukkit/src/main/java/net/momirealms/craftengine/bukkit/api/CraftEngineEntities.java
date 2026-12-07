package net.momirealms.craftengine.bukkit.api;

import net.momirealms.craftengine.bukkit.entity.BukkitEntityDefinition;
import net.momirealms.craftengine.bukkit.entity.BukkitEntityManager;
import net.momirealms.craftengine.bukkit.entity.CustomEntity;
import net.momirealms.craftengine.core.entity.EntityDefinition;
import net.momirealms.craftengine.core.entity.behavior.EntityController;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.function.Consumer;

public final class CraftEngineEntities {
    private CraftEngineEntities() {}

    @NotNull
    public static Map<Key, EntityDefinition> loadedEntities() {
        return BukkitEntityManager.instance().loadedEntities();
    }

    @Nullable
    public static BukkitEntityDefinition byId(@NotNull Key id) {
        return BukkitEntityManager.instance().getDefinitionOrNull(id);
    }

    @Nullable
    public static BukkitEntityDefinition byEntity(@NotNull Entity entity) {
        Object handle = CraftEntityProxy.INSTANCE.getEntity(entity);
        return handle instanceof CustomEntity custom ? (BukkitEntityDefinition) BukkitEntityManager.instance().getDefinitionOrNull(custom) : null;
    }

    @Nullable
    public static Key getCustomEntityId(@NotNull Entity entity) {
        String id = BukkitEntityManager.instance().getCustomIdOrNull(CraftEntityProxy.INSTANCE.getEntity(entity));
        return id == null || id.isEmpty() ? null : Key.ofCached(id);
    }

    public static boolean isCustomEntity(@NotNull Entity entity) {
        return getCustomEntityId(entity) != null;
    }

    @Nullable
    public static Entity spawn(@NotNull Location location, @NotNull Key id) {
        return spawn(location, id, null);
    }

    @Nullable
    public static Entity spawn(@NotNull Location location, @NotNull Key id, @Nullable Consumer<? super Entity> initializer) {
        return BukkitEntityManager.instance().spawn(location, id, initializer);
    }

    @Nullable
    public static <T extends EntityController> T getControllerOrNull(@NotNull Entity entity, @NotNull Class<T> type) {
        return BukkitEntityManager.instance().getControllerOrNull(entity, type);
    }

    @Nullable
    public static <T extends EntityController> T getControllerOrNull(@NotNull net.momirealms.craftengine.core.entity.Entity entity, @NotNull Class<T> type) {
        return BukkitEntityManager.instance().getControllerOrNull(entity, type);
    }
}
