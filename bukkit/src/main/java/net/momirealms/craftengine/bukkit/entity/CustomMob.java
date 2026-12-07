package net.momirealms.craftengine.bukkit.entity;

import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

public interface CustomMob {

    Key baseType();

    @Nullable
    MobDefinitionBinding binding();

    void binding(MobDefinitionBinding binding);
}
