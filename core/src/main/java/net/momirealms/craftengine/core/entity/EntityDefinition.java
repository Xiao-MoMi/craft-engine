package net.momirealms.craftengine.core.entity;

import net.momirealms.craftengine.core.entity.behavior.ConfiguredEntityBehavior;
import net.momirealms.craftengine.core.entity.goal.GoalSelectorConfig;
import net.momirealms.craftengine.core.entity.setting.EntitySettings;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class EntityDefinition {
    private final Key id;
    @Nullable
    private final Key base;
    private final EntitySettings settings;
    private final GoalSelectorConfig goalSelector;
    private final GoalSelectorConfig targetSelector;
    private final List<ConfiguredEntityBehavior<?>> behaviors;

    public EntityDefinition(Key id,
                            @Nullable Key base,
                            EntitySettings settings,
                            GoalSelectorConfig goalSelector,
                            GoalSelectorConfig targetSelector,
                            List<ConfiguredEntityBehavior<?>> behaviors) {
        this.id = id;
        this.base = base;
        this.settings = settings;
        this.goalSelector = goalSelector;
        this.targetSelector = targetSelector;
        this.behaviors = behaviors;
    }

    public Key id() {
        return this.id;
    }

    @Nullable
    public Key base() {
        return this.base;
    }

    public EntitySettings settings() {
        return this.settings;
    }

    public GoalSelectorConfig goalSelector() {
        return this.goalSelector;
    }

    public GoalSelectorConfig targetSelector() {
        return this.targetSelector;
    }

    public List<ConfiguredEntityBehavior<?>> behaviors() {
        return this.behaviors;
    }
}
