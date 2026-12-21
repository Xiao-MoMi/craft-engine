package net.momirealms.craftengine.core.entity.goal;

import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.plugin.config.ConfigValue;
import net.momirealms.craftengine.core.plugin.config.KnownResourceException;
import net.momirealms.craftengine.core.plugin.config.ResourceException;
import net.momirealms.craftengine.core.registry.BuiltInRegistries;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.ResourceConfigUtils;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

public record GoalSelectorConfig(Mode mode, List<Entry> entries) {
    public static final GoalSelectorConfig EMPTY = new GoalSelectorConfig(Mode.APPEND, List.of());

    public GoalSelectorConfig {
        entries = List.copyOf(entries);
    }

    public enum Mode {
        APPEND, REPLACE
    }

    public record Entry(Key type, GoalTemplate template) {
    }

    public static GoalSelectorConfig parse(@Nullable ConfigSection selectors, Goal.Selector selector, Key base, Path path, Consumer<ResourceException> errors) {
        if (selectors == null) {
            return EMPTY;
        }
        String name = selector.name().toLowerCase(Locale.ROOT);
        ConfigSection section = selectors.getSection(name);
        if (section == null) {
            return EMPTY;
        }
        Mode mode = section.getEnum("mode", Mode.class, Mode.APPEND);
        List<ConfigValue> values = section.getValue("entries", ConfigValue::getAsValueList, List.of());
        List<Entry> entries = new ArrayList<>(values.size());
        for (ConfigValue value : values) {
            ResourceConfigUtils.runCatching(path, value.path(), () -> {
                ConfigSection entry = value.getAsSection();
                Key id = Key.ce(entry.getNonEmptyString("type"));
                GoalType type = BuiltInRegistries.GOAL_TYPE.getValue(id);
                if (type == null) {
                    throw new KnownResourceException("resource.entity.goal.unknown_type", entry.assemblePath("type"), id.asString());
                }
                GoalFactory factory = type.factory();
                if (!factory.supportsSelector(selector)) {
                    throw new KnownResourceException("resource.entity.goal.unsupported_selector", entry.assemblePath("type"), id.asString(), name);
                }
                if (!factory.supportsBase(base)) {
                    throw new KnownResourceException("resource.entity.goal.unsupported_base", entry.assemblePath("type"), id.asString(), base.asString());
                }
                entries.add(new Entry(id, factory.parse(entry)));
            }, errors);
        }
        return new GoalSelectorConfig(mode, entries);
    }
}
