package net.momirealms.craftengine.bedrock.geyser.item;

import net.momirealms.craftengine.bedrock.geyser.proxy.registry.type.ItemMappingsProxy;
import org.cloudburstmc.protocol.bedrock.data.definitions.ItemDefinition;
import org.cloudburstmc.protocol.bedrock.data.inventory.ItemData;
import org.geysermc.geyser.inventory.GeyserItemStack;
import org.geysermc.geyser.registry.type.ItemMappings;
import org.geysermc.geyser.session.GeyserSession;
import org.geysermc.geyser.translator.item.CustomItemTranslator;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponents;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static net.momirealms.craftengine.bedrock.BedrockPackLayout.HEAD_PORTRAIT;

final class GeyserHeadItemViews {
    private final Map<String, ItemDefinition> head;
    private final Map<String, ItemDefinition> inventory;
    private final Set<String> portraits;
    private final ItemDefinition viewer;

    GeyserHeadItemViews(ItemMappings mappings, Map<String, String> identifiers, Set<String> portraits) {
        this.portraits = portraits;
        if (identifiers.isEmpty()) {
            this.head = Map.of();
            this.inventory = Map.of();
            this.viewer = portraits.isEmpty() ? null : mappings.getDefinition(GeyserPlayerHeads.VIEWER_HEAD);
            return;
        }
        Set<String> needed = new HashSet<>(identifiers.keySet());
        needed.addAll(identifiers.values());
        needed.add(GeyserPlayerHeads.VIEWER_HEAD);
        Map<String, ItemDefinition> definitions = HashMap.newHashMap(needed.size());
        Map<?, ?> byId = (Map<?, ?>) ItemMappingsProxy.INSTANCE.itemDefinitions(mappings);
        for (Object entry : byId.values()) {
            ItemDefinition definition = (ItemDefinition) entry;
            String id = definition.getIdentifier();
            if (needed.contains(id)) {
                definitions.put(id, definition);
                if (definitions.size() == needed.size()) {
                    break;
                }
            }
        }
        this.viewer = definitions.get(GeyserPlayerHeads.VIEWER_HEAD);
        this.head = HashMap.newHashMap(identifiers.size());
        this.inventory = HashMap.newHashMap(identifiers.size());
        identifiers.forEach((base, alias) -> {
            ItemDefinition baseItem = definitions.get(base);
            ItemDefinition headItem = definitions.get(alias);
            if (baseItem != null && headItem != null) {
                this.head.put(base, headItem);
                this.inventory.put(alias, baseItem);
            }
        });
    }

    boolean isPortrait(ItemData item) {
        return this.portraits.contains(item.getDefinition().getIdentifier());
    }

    ItemData containerPortrait(GeyserSession session, GeyserItemStack stack, ItemData item, @Nullable DataComponents components) {
        ItemDefinition icon = this.viewer;
        if (this.portraits.size() > 1) {
            DataComponents data = components == null ? stack.getAllComponents() : components;
            ItemDefinition model = GeyserWorldItemViews.inView(HEAD_PORTRAIT, () -> CustomItemTranslator.getCustomItem(session, stack.getAmount(), data, stack.getMapping(session)));
            if (model != null && this.portraits.contains(model.getIdentifier())) {
                icon = model;
            }
        }
        return item.toBuilder().definition(icon).blockDefinition(null).build();
    }

    ItemData equipped(ItemData item) {
        return replace(item, this.head);
    }

    @Nullable
    ItemData restore(@Nullable ItemData item) {
        return replace(item, this.inventory);
    }

    private static ItemData replace(ItemData item, Map<String, ItemDefinition> definitions) {
        if (item == null || definitions.isEmpty()) {
            return item;
        }
        ItemDefinition replacement = definitions.get(item.getDefinition().getIdentifier());
        return replacement == null ? item : item.toBuilder().definition(replacement).build();
    }
}
