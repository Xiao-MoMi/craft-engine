package net.momirealms.craftengine.bukkit.entity;

import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

public interface CustomEntity {

    Key baseType();

    @Nullable
    EntityDefinitionBinding binding();

    void binding(EntityDefinitionBinding binding);
}
