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
import org.geysermc.geyser.skin.SkinManager;
import org.geysermc.mcprotocollib.auth.GameProfile;
import org.geysermc.mcprotocollib.auth.texture.Texture;
import org.geysermc.mcprotocollib.auth.texture.TextureType;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.ResolvableProfile;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponentTypes;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponents;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class GeyserHeadItemViews {
    private static final Skin VIEWER = new Skin(null, Map.of(), true);
    private final Map<String, ItemDefinition> head;
    private final Map<String, ItemDefinition> inventory;
    private final Map<String, Skin> byName;
    private final Map<UUID, Skin> byUuid;
    private final Map<String, Skin> byHash = new HashMap<>();
    private final Map<ItemDefinition, Skin> bySkull = new IdentityHashMap<>();
    private final Set<String> viewerModels = new HashSet<>();
    private final Set<String> displayItems = new HashSet<>();
    private final boolean hasSlotHeads;

    GeyserHeadItemViews(ItemMappings mappings, Map<String, String> identifiers, Map<String, Model> models, PlayerHeadList playerHeads) {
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
        // 同一皮肤可以只绑定物品模型，没有对应的可放置头颅。
        models.forEach((id, model) -> model.skins().forEach((hash, display) -> {
            ItemDefinition item = definitions.get(display);
            if (item != null) {
                Skin skin = this.byHash.computeIfAbsent(hash, key -> new Skin(skull(mappings, key), HashMap.newHashMap(2), false));
                skin.models().put(id, item);
            }
        }));
        for (Skin skin : this.byHash.values()) {
            if (skin.skull() != null) {
                this.bySkull.put(skin.skull(), skin);
            }
        }
        this.byName = this.registeredHeads(mappings, playerHeads.names());
        this.byUuid = this.registeredHeads(mappings, playerHeads.uuids());
        this.hasSlotHeads = !this.viewerModels.isEmpty() || !this.byHash.isEmpty() || !this.byName.isEmpty() || !this.byUuid.isEmpty();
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

    private <K> Map<K, Skin> registeredHeads(ItemMappings mappings, Map<K, String> aliases) {
        if (aliases.isEmpty()) {
            return Map.of();
        }
        Map<K, Skin> definitions = HashMap.newHashMap(aliases.size());
        aliases.forEach((key, hash) -> {
            Skin skin = this.byHash.get(hash);
            if (skin == null) {
                ItemDefinition skull = skull(mappings, hash);
                if (skull == null) {
                    return;
                }
                skin = new Skin(skull, Map.of(), false);
            }
            definitions.put(key, skin);
        });
        return Map.copyOf(definitions);
    }

    boolean isSlotHead(ItemData item) {
        return this.hasSlotHeads && item.getDamage() == 0 && GeyserPlayerHeads.isHead(item.getDefinition().getIdentifier());
    }

    @Nullable
    private Skin fromProfile(@Nullable ResolvableProfile profile) {
        if (profile == null || ResolvableProfileProxy.INSTANCE.body(profile) != null) {
            return null;
        }
        GameProfile owner = profile.getProfile();
        if (owner.getProperty("textures") != null) {
            if (this.byHash.isEmpty()) {
                return null;
            }
            Texture texture = SkinManager.getTextureDataFromProfile(owner, TextureType.SKIN);
            return texture == null ? null : this.byHash.get(texture.getHash());
        }
        if (!profile.isDynamic()) {
            return null;
        }
        UUID id = owner.getId();
        if (GeyserPlayerHeads.hasId(id)) {
            return this.byUuid.get(id);
        }
        String name = owner.getName();
        return name == null || this.byName.isEmpty() ? null : this.byName.get(name.toLowerCase(Locale.ROOT));
    }

    boolean isSlotReplacement(ItemData item) {
        String identifier = item.getDefinition().getIdentifier();
        return this.viewerModels.contains(identifier) || this.displayItems.contains(identifier) || this.hasSlotHeads && GeyserPlayerHeads.isCustomSkull(identifier);
    }

    @Nullable
    Skin resolve(GeyserPlayer player, ItemDefinition original, GeyserItemStack stack) {
        ResolvableProfile profile = stack.getComponent(DataComponentTypes.PROFILE);
        Skin skin = GeyserPlayerHeads.isCustomSkull(original.getIdentifier()) ? this.bySkull.get(original) : this.fromProfile(profile);
        if (!this.viewerModels.isEmpty() && player.headModelsLoaded() && GeyserPlayerHeads.isViewer(player.session(), profile)) {
            return skin == null ? VIEWER : new Skin(skin.skull(), skin.models(), true);
        }
        return skin;
    }

    @Nullable
    ItemDefinition display(
            Skin skin,
            GeyserPlayer player,
            GeyserItemRuntime runtime,
            GeyserItemStack stack,
            @Nullable DataComponents components,
            boolean selected
    ) {
        ItemDefinition fallback = skin.skull();
        if (!player.headModelsLoaded() || (!skin.viewer() && skin.models().isEmpty())) {
            return fallback;
        }
        ItemDefinition model = runtime.headModel(stack, components, selected);
        if (model == null) {
            return fallback;
        }
        String id = model.getIdentifier();
        // 本人包覆盖主包的 Steve 贴图。缺少本人包时优先使用已登记的同款皮肤模型。
        if (skin.viewer() && this.viewerModels.contains(id)) {
            if (player.viewerPackLoaded()) {
                return model;
            }
            fallback = model;
        }
        return skin.models().getOrDefault(id, fallback);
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

    record Skin(@Nullable ItemDefinition skull, Map<String, ItemDefinition> models, boolean viewer) {
    }
}
