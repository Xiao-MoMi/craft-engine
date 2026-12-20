package net.momirealms.craftengine.bedrock.geyser.item;

import net.momirealms.craftengine.bedrock.PlayerHeadList;
import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayer;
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
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static net.momirealms.craftengine.bedrock.BedrockPackLayout.HEAD_MODEL;

final class GeyserHeadItemViews {
    private final Map<String, ItemDefinition> head;
    private final Map<String, ItemDefinition> inventory;
    private final Map<String, ItemDefinition> byName;
    private final Map<UUID, ItemDefinition> byUuid;
    private final Set<String> viewerModels = new HashSet<>();
    private final Set<String> displayItems = new HashSet<>();
    private final Map<ItemDefinition, Map<String, ItemDefinition>> modelsBySkin = new IdentityHashMap<>();

    GeyserHeadItemViews(ItemMappings mappings, Map<String, String> identifiers, Map<String, Model> models, PlayerHeadList playerHeads) {
        this.byName = registeredHeads(mappings, playerHeads.names());
        this.byUuid = registeredHeads(mappings, playerHeads.uuids());
        models.forEach((id, model) -> {
            if (model.viewer()) {
                this.viewerModels.add(id);
            }
            this.displayItems.addAll(model.skins().values());
        });
        Set<String> needed = new HashSet<>(this.displayItems);
        needed.addAll(identifiers.keySet());
        needed.addAll(identifiers.values());
        Map<String, ItemDefinition> definitions = definitions(mappings, needed);
        // Geyser 已把原生头颅翻译为当前协议的物品定义。复用其身份，槽位更新时无需重新解析纹理。
        models.forEach((id, model) -> model.skins().forEach((hash, display) -> {
            ItemDefinition skin = skull(mappings, hash);
            ItemDefinition item = definitions.get(display);
            if (skin != null && item != null) {
                this.modelsBySkin.computeIfAbsent(skin, ignored -> new HashMap<>(2)).put(id, item);
            }
        }));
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

    private static Map<String, ItemDefinition> definitions(ItemMappings mappings, Set<String> needed) {
        if (needed.isEmpty()) {
            return Map.of();
        }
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
        return definitions;
    }

    @Nullable
    private static ItemDefinition skull(ItemMappings mappings, String hash) {
        CustomSkull skull = BlockRegistries.CUSTOM_SKULLS.get(hash);
        if (skull == null) {
            return null;
        }
        Map<?, ?> items = (Map<?, ?>) ItemMappingsProxy.INSTANCE.customBlockItemDefinitions(mappings);
        return (ItemDefinition) items.get(skull.getCustomBlockData());
    }

    private static <K> Map<K, ItemDefinition> registeredHeads(ItemMappings mappings, Map<K, String> aliases) {
        if (aliases.isEmpty()) {
            return Map.of();
        }
        Map<K, ItemDefinition> definitions = HashMap.newHashMap(aliases.size());
        aliases.forEach((key, hash) -> {
            ItemDefinition item = skull(mappings, hash);
            if (item != null) {
                definitions.put(key, item);
            }
        });
        return Map.copyOf(definitions);
    }

    boolean hasCollected() {
        return !this.byUuid.isEmpty() || !this.byName.isEmpty();
    }

    boolean hasViewerModels() {
        return !this.viewerModels.isEmpty();
    }

    boolean hasModels(ItemDefinition skin) {
        return this.modelsBySkin.containsKey(skin);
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
        return this.viewerModels.contains(identifier) || this.displayItems.contains(identifier) || this.hasCollected() && GeyserPlayerHeads.isCustomSkull(identifier);
    }

    @Nullable
    ItemDefinition display(GeyserPlayer player, GeyserItemStack stack, @Nullable DataComponents components, boolean viewer, @Nullable ItemDefinition skin) {
        Map<String, ItemDefinition> models = this.modelsBySkin.get(skin);
        if (!viewer && models == null) {
            return skin;
        }
        GeyserSession session = player.session();
        DataComponents data = components == null ? stack.getAllComponents() : components;
        ItemDefinition model = GeyserWorldItemViews.inView(HEAD_MODEL, () -> CustomItemTranslator.getCustomItem(session, stack.getAmount(), data, stack.getMapping(session)));
        if (model == null) {
            return skin;
        }
        String id = model.getIdentifier();
        if (viewer && this.viewerModels.contains(id)) {
            // 本人包覆盖主包的 Steve 贴图。缺少本人包时，优先使用已登记的同款皮肤模型。
            if (models != null && !player.viewerPackLoaded()) {
                return models.getOrDefault(id, model);
            }
            return model;
        }
        return models == null ? skin : models.getOrDefault(id, skin);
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

    record Model(boolean viewer, Map<String, String> skins) {
    }
}
