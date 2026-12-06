package net.momirealms.craftengine.core.util;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class KeyMatcher {
    private KeyMatcher() {}

    @Nullable
    public static Predicate<Key> create(Set<Key> ids, List<Pattern> patterns) {
        if (patterns.isEmpty()) {
            return ids.isEmpty() ? null : ids::contains;
        }
        // Matchers are local to one resolver or registration plan; compiled patterns are shared.
        Matcher[] matchers = new Matcher[patterns.size()];
        for (int i = 0; i < matchers.length; i++) {
            matchers[i] = patterns.get(i).matcher("");
        }
        return id -> {
            if (ids.contains(id)) {
                return true;
            }
            String fullId = id.asString();
            for (Matcher matcher : matchers) {
                if (matcher.reset(fullId).matches()) {
                    return true;
                }
            }
            return false;
        };
    }
}
