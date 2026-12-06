package net.momirealms.craftengine.core.entity;

import net.momirealms.craftengine.core.entity.goal.GoalSelectorConfig;
import net.momirealms.craftengine.core.entity.setting.EntitySettings;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

public final class EntityDefinition {
    private final Key id;
    private final @Nullable Key base;
    private final EntitySettings settings;
    private final GoalSelectorConfig goalSelector;
    private final GoalSelectorConfig targetSelector;

    public EntityDefinition(Key id, EntitySettings settings) {
        this(id, null, settings);
    }

    public EntityDefinition(Key id, @Nullable Key base, EntitySettings settings) {
        this(id, base, settings, GoalSelectorConfig.EMPTY, GoalSelectorConfig.EMPTY);
    }

    public EntityDefinition(Key id, @Nullable Key base, EntitySettings settings, GoalSelectorConfig goalSelector, GoalSelectorConfig targetSelector) {
        this.id = id;
        this.base = base;
        this.settings = settings;
        this.goalSelector = goalSelector;
        this.targetSelector = targetSelector;
    }

    public Key id() {
        return this.id;
    }

    public @Nullable Key base() {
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
}
