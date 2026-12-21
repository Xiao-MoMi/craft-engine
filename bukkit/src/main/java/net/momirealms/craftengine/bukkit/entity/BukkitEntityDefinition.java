package net.momirealms.craftengine.bukkit.entity;

import net.momirealms.craftengine.bukkit.plugin.injector.CustomEntityGenerator;
import net.momirealms.craftengine.core.entity.EntityDefinition;
import net.momirealms.craftengine.core.entity.behavior.ConfiguredEntityBehavior;
import net.momirealms.craftengine.core.entity.goal.GoalSelectorConfig;
import net.momirealms.craftengine.core.entity.setting.EntitySettings;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public final class BukkitEntityDefinition extends EntityDefinition {
    @Nullable
    private final CustomEntityGenerator generator;

    BukkitEntityDefinition(Key id, @Nullable Key base, EntitySettings settings, GoalSelectorConfig goalSelector,
                          GoalSelectorConfig targetSelector, List<ConfiguredEntityBehavior<?>> behaviors,
                          @Nullable CustomEntityGenerator generator) {
        super(id, base, settings, goalSelector, targetSelector, behaviors);
        this.generator = generator;
    }

    @Nullable
    CustomEntityGenerator generator() {
        return this.generator;
    }
}
