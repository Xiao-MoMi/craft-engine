package net.momirealms.craftengine.core.item;

import net.momirealms.craftengine.core.util.Key;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

record ItemPathIndex(Map<String, ItemDefinition> unique, Map<String, List<String>> ambiguous) {

    static ItemPathIndex build(Map<Key, ItemDefinition> definitions) {
        Map<String, ItemDefinition> unique = new HashMap<>();
        Map<String, List<String>> ambiguous = new HashMap<>();
        for (Map.Entry<Key, ItemDefinition> entry : definitions.entrySet()) {
            Key id = entry.getKey();
            String path = id.value();
            ItemDefinition first = unique.putIfAbsent(path, entry.getValue());
            if (first != null) {
                List<String> candidates = ambiguous.computeIfAbsent(path, ignored -> new ArrayList<>());
                if (candidates.isEmpty()) {
                    candidates.add(first.id().asString());
                }
                candidates.add(id.asString());
            }
        }
        unique.keySet().removeAll(ambiguous.keySet());
        ambiguous.replaceAll((path, candidates) -> candidates.stream().sorted().toList());
        return new ItemPathIndex(Map.copyOf(unique), Map.copyOf(ambiguous));
    }
}
