package net.momirealms.craftengine.bedrock.geyser.item;

import com.google.common.collect.SortedSetMultimap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.momirealms.craftengine.bedrock.PlayerHeadList;
import net.momirealms.craftengine.bedrock.geyser.item.predicate.GeyserItemPredicates;
import org.geysermc.geyser.api.item.custom.v2.CustomItemDefinition;
import org.geysermc.geyser.api.predicate.MinecraftPredicate;
import org.geysermc.geyser.api.predicate.context.item.ItemPredicateContext;
import org.geysermc.geyser.item.GeyserCustomMappingData;
import org.geysermc.geyser.registry.type.ItemMapping;
import org.geysermc.geyser.registry.type.ItemMappings;

import java.util.*;

final class GeyserItemBindingPlan {
    private final Set<String> contextual;
    final Set<String> selected;
    final boolean usesDimension;
    final Map<String, GeyserItemTints> tints;
    private final Map<String, String> heads;
    private final Map<String, GeyserHeadItemViews.Model> headModels;
    private final PlayerHeadList playerHeads;
    private final Map<ItemMappings, Bindings> byMappings = new IdentityHashMap<>();

    GeyserItemBindingPlan(Map<String, CustomItemDefinition> definitions, Map<String, String> heads, Map<String, GeyserItemTints> tints, Map<String, GeyserHeadItemViews.Model> headModels, PlayerHeadList playerHeads) {
        Set<String> contextual = new HashSet<>();
        Set<String> selectedModels = new HashSet<>();
        boolean dimension = false;
        for (CustomItemDefinition definition : definitions.values()) {
            for (MinecraftPredicate<? super ItemPredicateContext> predicate : definition.predicates()) {
                if (GeyserItemPredicates.requiresSession(predicate)) {
                    contextual.add(definition.bedrockIdentifier().toString());
                    if (GeyserItemPredicates.usesSelection(predicate)) {
                        selectedModels.add(definition.model().toString());
                    } else {
                        dimension = true;
                    }
                }
            }
        }
        Set<String> selected = new HashSet<>();
        for (CustomItemDefinition definition : definitions.values()) {
            if (selectedModels.contains(definition.model().toString())) {
                selected.add(definition.bedrockIdentifier().toString());
            }
        }
        this.contextual = Set.copyOf(contextual);
        this.selected = Set.copyOf(selected);
        this.usesDimension = dimension;
        this.heads = Map.copyOf(heads);
        this.headModels = headModels;
        this.playerHeads = playerHeads;
        this.tints = Map.copyOf(tints);
    }

    Bindings forMappings(ItemMappings original, ItemMappings palette) {
        if (original != palette) {
            return this.prepare(original);
        }
        synchronized (this.byMappings) {
            return this.byMappings.computeIfAbsent(original, this::prepare);
        }
    }

    private Bindings prepare(ItemMappings original) {
        IntArrayList affected = new IntArrayList();
        Set<CustomItemDefinition> contextual = Collections.newSetFromMap(new IdentityHashMap<>());
        if (!this.contextual.isEmpty()) {
            ItemMapping[] items = original.getItems();
            for (int index = 0; index < items.length; index++) {
                SortedSetMultimap<?, GeyserCustomMappingData> mappings = items[index].getCustomItemDefinitions();
                if (mappings != null) {
                    boolean bind = false;
                    for (GeyserCustomMappingData mapping : mappings.values()) {
                        if (this.contextual.contains(mapping.definition().bedrockIdentifier().toString())) {
                            contextual.add(mapping.definition());
                            bind = true;
                        }
                    }
                    if (bind) {
                        affected.add(index);
                    }
                }
            }
        }
        return new Bindings(affected.toIntArray(), contextual, new GeyserHeadItemViews(original, this.heads, this.headModels, this.playerHeads));
    }

    record Bindings(int[] affected, Set<CustomItemDefinition> contextual, GeyserHeadItemViews heads) {
    }
}
