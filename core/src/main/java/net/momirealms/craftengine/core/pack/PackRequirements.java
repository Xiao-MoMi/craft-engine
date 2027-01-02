package net.momirealms.craftengine.core.pack;

import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public record PackRequirements(@Nullable String minecraft, Map<String, String> plugins, Map<String, String> dependencyVersions) {
    private static final Pattern VERSION = Pattern.compile("[vV]?(\\d++(?:\\.\\d++)*+)(?:[-+][\\w.+-]+)?");
    private static final Pattern REQUIREMENT = Pattern.compile("(>=|<=|=|>|<)?\\s*" + VERSION.pattern());
    static final PackRequirements NONE = new PackRequirements(null, Map.of(), Map.of());

    public PackRequirements {
        plugins = checkedVersions(plugins, "requirements.plugins");
        dependencyVersions = checkedVersions(dependencyVersions, "dependencies");
        check(minecraft, "requirements.minecraft");
    }

    static PackRequirements read(ConfigSection section) {
        ConfigSection requirements = section.getSection("requirements");
        boolean versioned = section.get("dependencies") instanceof Map<?, ?>;
        if (requirements == null && !versioned) {
            return NONE;
        }
        String minecraft = requirements == null ? null : requirements.getString("minecraft");
        Map<String, String> plugins = requirements == null ? Map.of() : pluginVersions(requirements);
        Map<String, String> dependencies = versioned ? versions(section, "dependencies") : Map.of();
        return new PackRequirements(minecraft, plugins, dependencies);
    }

    private static Map<String, String> pluginVersions(ConfigSection requirements) {
        String legacy = requirements.getString("craftengine");
        if (requirements.get("plugins") == null) {
            return legacy == null ? Map.of() : Map.of("CraftEngine", legacy);
        }
        Map<String, String> plugins = versions(requirements, "plugins");
        if (legacy != null) {
            plugins.putIfAbsent("CraftEngine", legacy);
        }
        return plugins;
    }

    private static Map<String, String> versions(ConfigSection section, String key) {
        Map<String, String> versions = new LinkedHashMap<>();
        if (section.get(key) instanceof Map<?, ?>) {
            ConfigSection entries = section.getSection(key);
            for (String id : entries.keySet()) {
                versions.put(id, entries.getString(id, "*"));
            }
        } else {
            for (String id : names(section, key)) {
                versions.put(id, "*");
            }
        }
        return versions;
    }

    static List<String> names(ConfigSection section, String key) {
        Object raw = section.get(key);
        if (raw == null) {
            return List.of();
        }
        if (raw instanceof List<?> names) {
            for (Object name : names) {
                checkName(name, key);
            }
        } else {
            checkName(raw, key);
        }
        return section.getStringList(key);
    }

    private static void checkName(Object value, String key) {
        if (value == null || value instanceof Map<?, ?> || value instanceof List<?> || value.toString().isBlank()) {
            throw new IllegalArgumentException("Invalid ID in " + key);
        }
    }

    private static Map<String, String> checkedVersions(Map<String, String> versions, String key) {
        if (versions.isEmpty()) {
            return Map.of();
        }
        versions.forEach((id, selector) -> {
            checkName(id, key);
            check(selector, key + "." + id);
        });
        return Collections.unmodifiableMap(new LinkedHashMap<>(versions));
    }

    private static void check(@Nullable String selector, String key) {
        if (selector != null && !selector.equals("*") && !REQUIREMENT.matcher(selector).matches()) {
            throw new IllegalArgumentException("Invalid version requirement " + key + " = " + selector);
        }
    }

    static boolean matches(@Nullable String selector, @Nullable String version) {
        if (selector == null || selector.equals("*")) {
            return true;
        }
        if (version == null) {
            return false;
        }
        Matcher required = REQUIREMENT.matcher(selector);
        Matcher actual = VERSION.matcher(version);
        if (!required.matches() || !actual.matches()) {
            return false;
        }
        // Compare numeric components, so 1.10 > 1.9 and CE 27.1-SNAPSHOT satisfies >=27.1.
        int order = compare(actual.group(1), required.group(2));
        String operator = required.group(1);
        return switch (operator == null ? "=" : operator) {
            case ">=" -> order >= 0;
            case "<=" -> order <= 0;
            case ">" -> order > 0;
            case "<" -> order < 0;
            default -> order == 0;
        };
    }

    private static int compare(String left, String right) {
        String[] a = left.split("\\.");
        String[] b = right.split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            String x = i < a.length ? normalized(a[i]) : "0";
            String y = i < b.length ? normalized(b[i]) : "0";
            int difference = Integer.compare(x.length(), y.length());
            if (difference == 0) {
                difference = x.compareTo(y);
            }
            if (difference != 0) {
                return difference;
            }
        }
        return 0;
    }

    private static String normalized(String value) {
        int first = 0;
        while (first < value.length() - 1 && value.charAt(first) == '0') {
            first++;
        }
        return value.substring(first);
    }
}
