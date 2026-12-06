package net.momirealms.craftengine.bukkit.entity;

import net.momirealms.craftengine.core.entity.EntityDefinition;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

public interface CustomMob {

    Key baseType();

    @Nullable
    EntityDefinition boundDefinition();

    void boundDefinition(@Nullable EntityDefinition definition);
}
