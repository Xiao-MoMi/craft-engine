package net.momirealms.craftengine.core.plugin.config.yaml;

import net.momirealms.craftengine.core.util.VersionHelper;

import java.util.Objects;
import java.util.function.Predicate;

public final class YamlConditions {
    public static final Predicate<String> DEFAULT_PREDICATE = YamlConditions::isVersionMatch;
    private static volatile Predicate<String> predicate = DEFAULT_PREDICATE;

    private YamlConditions() {
    }

    public static void setPredicate(Predicate<String> predicate) {
        YamlConditions.predicate = Objects.requireNonNull(predicate, "predicate");
    }

    static boolean test(String condition) {
        return predicate.test(condition);
    }

    private static boolean isVersionMatch(String versionSpec) {
        int index = versionSpec.indexOf('~');
        if (index != -1) {
            int min = VersionHelper.parseVersionToInteger(versionSpec.substring(0, index));
            int max = VersionHelper.parseVersionToInteger(versionSpec.substring(index + 1));
            return VersionHelper.version >= min && VersionHelper.version <= max;
        }

        char firstChar = versionSpec.charAt(0);
        int version = VersionHelper.parseVersionToInteger(versionSpec);
        if (firstChar == '>') {
            return versionSpec.charAt(1) == '=' ? VersionHelper.version >= version : VersionHelper.version > version;
        } else if (firstChar == '<') {
            return versionSpec.charAt(1) == '=' ? VersionHelper.version <= version : VersionHelper.version < version;
        } else {
            return VersionHelper.version == version;
        }
    }
}
