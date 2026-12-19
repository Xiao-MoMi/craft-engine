package net.momirealms.craftengine.bedrock.geyser.item;

import net.momirealms.craftengine.bedrock.PlayerHeadList;
import net.momirealms.craftengine.bedrock.geyser.proxy.item.ResolvableProfileProxy;
import net.momirealms.craftengine.bedrock.geyser.proxy.registry.type.ItemMappingsProxy;
import org.cloudburstmc.protocol.bedrock.data.definitions.ItemDefinition;
import org.cloudburstmc.protocol.bedrock.data.inventory.ItemData;
import org.geysermc.geyser.inventory.GeyserItemStack;
import org.geysermc.geyser.registry.BlockRegistries;
import org.geysermc.geyser.registry.type.CustomSkull;
import org.geysermc.geyser.registry.type.ItemMappings;
import org.geysermc.geyser.session.GeyserSession;
import org.geysermc.geyser.translator.item.CustomItemTranslator;
import org.geysermc.mcprotocollib.auth.GameProfile;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.ResolvableProfile;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponents;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static net.momirealms.craftengine.bedrock.BedrockPackLayout.HEAD_PORTRAIT;

final class GeyserHeadItemViews {
    private final Map<String, ItemDefinition> head;
    private final Map<String, ItemDefinition> inventory;
    private final Map<String, ItemDefinition> byName;
    private final Map<UUID, ItemDefinition> byUuid;
    private final Set<String> portraits;
    private final ItemDefinition viewer;

    GeyserHeadItemViews(ItemMappings mappings, Map<String, String> identifiers, Set<String> portraits, PlayerHeadList playerHeads) {
        this.byName = registeredHeads(mappings, playerHeads.names());
        this.byUuid = registeredHeads(mappings, playerHeads.uuids());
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

    private static <K> Map<K, ItemDefinition> registeredHeads(ItemMappings mappings, Map<K, String> aliases) {
        if (aliases.isEmpty()) {
            return Map.of();
        }
        Map<?, ?> items = (Map<?, ?>) ItemMappingsProxy.INSTANCE.customBlockItemDefinitions(mappings);
        Map<K, ItemDefinition> definitions = HashMap.newHashMap(aliases.size());
        aliases.forEach((key, hash) -> {
            CustomSkull skull = BlockRegistries.CUSTOM_SKULLS.get(hash);
            if (skull != null) {
                ItemDefinition item = (ItemDefinition) items.get(skull.getCustomBlockData());
                if (item != null) {
                    definitions.put(key, item);
                }
            }
        });
        return Map.copyOf(definitions);
    }

    boolean hasCollected() {
        return !this.byUuid.isEmpty() || !this.byName.isEmpty();
    }

    @Nullable
    ItemDefinition collected(@Nullable ResolvableProfile profile) {
        if (profile == null || !profile.isDynamic() || ResolvableProfileProxy.INSTANCE.body(profile) != null) {
            return null;
        }
        GameProfile owner = profile.getProfile();
        UUID id = owner.getId();
        ItemDefinition item;
        if (GeyserPlayerHeads.hasId(id)) {
            item = this.byUuid.get(id);
        } else {
            String name = owner.getName();
            if (name == null || this.byName.isEmpty()) {
                return null;
            }
            item = this.byName.get(name.toLowerCase(Locale.ROOT));
        }
        return item != null && owner.getProperty("textures") == null ? item : null;
    }

    boolean isSlotReplacement(ItemData item) {
        String identifier = item.getDefinition().getIdentifier();
        return this.portraits.contains(identifier) || this.hasCollected() && GeyserPlayerHeads.isCustomSkull(identifier);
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
