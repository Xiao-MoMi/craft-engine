package net.momirealms.craftengine.bedrock.geyser.item;

import com.google.common.collect.SortedSetMultimap;
import net.momirealms.craftengine.bedrock.PlayerHeadList;
import net.momirealms.craftengine.bedrock.geyser.pack.GeyserHeadModels.MaterialSource;
import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayer;
import net.momirealms.craftengine.bedrock.geyser.proxy.item.ResolvableProfileProxy;
import net.momirealms.craftengine.bedrock.geyser.proxy.registry.type.ItemMappingsProxy;
import org.cloudburstmc.protocol.bedrock.data.definitions.ItemDefinition;
import org.cloudburstmc.protocol.bedrock.data.inventory.ItemData;
import org.geysermc.geyser.inventory.GeyserItemStack;
import org.geysermc.geyser.item.GeyserCustomMappingData;
import org.geysermc.geyser.item.Items;
import org.geysermc.geyser.registry.BlockRegistries;
import org.geysermc.geyser.registry.type.CustomSkull;
import org.geysermc.geyser.registry.type.ItemMappings;
import org.geysermc.geyser.skin.SkinManager;
import org.geysermc.mcprotocollib.auth.GameProfile;
import org.geysermc.mcprotocollib.auth.texture.Texture;
import org.geysermc.mcprotocollib.auth.texture.TextureType;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.ResolvableProfile;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponent;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponentType;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponentTypes;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponents;
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class GeyserHeadItemViews {
    private static final Skin VIEWER = new Skin(null, Map.of(), MaterialSource.SHARED, true, null);
    private final Map<String, ItemDefinition> head;
    private final Map<String, ItemDefinition> inventory;
    private final Map<String, Skin> byName;
    private final Map<UUID, Skin> byUuid;
    private final Map<String, Skin> byHash = new HashMap<>();
    private final Map<ItemDefinition, Skin> bySkull = new IdentityHashMap<>();
    private final Set<String> viewerModels = new HashSet<>();
    private final Map<String, ItemDefinition> heldViewers = new HashMap<>();
    private final Map<String, ItemDefinition> heldFallbacks = new HashMap<>();
    private final Map<String, ItemDefinition> worldViewers = new HashMap<>();
    private final Map<String, String> displayModels;
    private final Map<ItemDefinition, DataComponent<?, ?>> worldKeys = new IdentityHashMap<>();
    private final Set<String> displayItems = new HashSet<>();
    private final boolean hasSlotHeads;

    GeyserHeadItemViews(ItemMappings mappings, Map<String, String> identifiers, Plan plan) {
        this.displayModels = plan.displayModels();
        Set<String> needed = new HashSet<>();
        plan.models().forEach((id, model) -> {
            if (model.viewer() && !plan.worldViewers().containsKey(id)) {
                this.viewerModels.add(id);
            }
            if (plan.worldViewers().containsKey(id)) {
                needed.addAll(model.skins().values());
            } else {
                this.displayItems.addAll(model.skins().values());
                if (model.heldViewer() != null) {
                    this.displayItems.add(model.heldViewer());
                }
                if (model.heldFallback() != null) {
                    this.displayItems.add(model.heldFallback());
                }
            }
        });
        if (!plan.worldViewers().isEmpty()) {
            needed.addAll(plan.worldViewers().values());
            needed.remove(null);
            this.indexWorldKeys(mappings.getMapping(Items.PLAYER_HEAD).getCustomItemDefinitions(), DataComponentTypes.ITEM_MODEL, needed);
        }
        needed.addAll(this.displayItems);
        needed.addAll(identifiers.keySet());
        needed.addAll(identifiers.values());
        Map<String, ItemDefinition> definitions = definitions(mappings, needed);
        plan.worldViewers().forEach((id, viewer) -> this.worldViewers.put(id, viewer == null ? null : definitions.get(viewer)));
        plan.models().forEach((id, model) -> {
            if (model.heldViewer() != null) {
                this.heldViewers.put(id, definitions.get(model.heldViewer()));
            }
            if (model.heldFallback() != null) {
                this.heldFallbacks.put(id, definitions.get(model.heldFallback()));
            }
        });
        // 同一皮肤可以只绑定物品模型，没有对应的可放置头颅。
        plan.models().forEach((id, model) -> model.skins().forEach((hash, display) -> {
            ItemDefinition item = definitions.get(display);
            if (item != null) {
                Skin skin = this.byHash.computeIfAbsent(hash, key -> plan.skin(mappings, key, HashMap.newHashMap(2)));
                skin.models().put(id, item);
            }
        }));
        for (String hash : plan.displaySkins().keySet()) {
            this.byHash.computeIfAbsent(hash, key -> plan.skin(mappings, key, Map.of()));
        }
        for (Skin skin : this.byHash.values()) {
            if (skin.skull() != null) {
                this.bySkull.put(skin.skull(), skin);
            }
        }
        this.byName = this.registeredHeads(mappings, plan, plan.players().names());
        this.byUuid = this.registeredHeads(mappings, plan, plan.players().uuids());
        this.hasSlotHeads = !this.viewerModels.isEmpty() || !this.heldViewers.isEmpty() || !this.byHash.isEmpty() || !this.byName.isEmpty() || !this.byUuid.isEmpty();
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

    private <K> void indexWorldKeys(SortedSetMultimap<K, GeyserCustomMappingData> mappings, DataComponentType<K> type, Set<String> needed) {
        // 使用平台注册的模型键，避免在扩展内构造重定位前的 Adventure Key。
        for (Map.Entry<K, GeyserCustomMappingData> entry : mappings.entries()) {
            ItemDefinition item = entry.getValue().itemDefinition();
            if (needed.contains(item.getIdentifier())) {
                this.worldKeys.put(item, type.getDataComponentFactory().create(type, entry.getKey()));
            }
        }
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

    private <K> Map<K, Skin> registeredHeads(ItemMappings mappings, Plan plan, Map<K, String> aliases) {
        if (aliases.isEmpty()) {
            return Map.of();
        }
        Map<K, Skin> definitions = HashMap.newHashMap(aliases.size());
        aliases.forEach((key, hash) -> {
            Skin skin = this.byHash.get(hash);
            if (skin == null) {
                if (plan.sources().getOrDefault(hash, MaterialSource.GEYSER) != MaterialSource.GEYSER) {
                    return;
                }
                ItemDefinition skull = skull(mappings, hash);
                if (skull == null) {
                    return;
                }
                skin = new Skin(skull, Map.of(), MaterialSource.GEYSER, false, null);
            }
            definitions.put(key, skin);
        });
        return Map.copyOf(definitions);
    }

    boolean isSlotHead(ItemData item) {
        if (!this.hasSlotHeads || item.getDamage() != 0) {
            return false;
        }
        String id = item.getDefinition().getIdentifier();
        return GeyserPlayerHeads.isHead(id) || this.heldViewers.containsKey(id);
    }

    boolean hasHeldFallbacks() {
        return !this.heldFallbacks.isEmpty();
    }

    boolean isHeldHead(ItemData item) {
        return (this.hasHeldFallbacks() || !this.heldViewers.isEmpty()) && this.isSlotHead(item);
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

    boolean isWorldHead(String id) {
        return this.worldViewers.containsKey(id);
    }

    boolean hasWorldHeads() {
        return !this.worldViewers.isEmpty();
    }

    boolean isDisplayHead(String id) {
        return this.displayModels.containsKey(id);
    }

    int displaySkin(GeyserPlayer player, String id, @Nullable ResolvableProfile profile) {
        if (profile == null || !player.headModelsLoaded()) {
            return 0;
        }
        if (player.viewerPackLoaded() && GeyserPlayerHeads.isViewer(player.session(), profile)) {
            return 1;
        }
        Skin skin = this.fromProfile(profile);
        if (skin == null || skin.display() == null || !skin.sourceAvailable(player)) {
            return 0;
        }
        DisplaySkin display = skin.display();
        return display.models().contains(this.displayModels.get(id)) ? display.index() : 0;
    }

    @Nullable
    DataComponent<?, ?> worldKey(GeyserPlayer player, String id, ResolvableProfile profile) {
        return this.worldKeys.get(this.worldHead(player, id, profile));
    }

    @Nullable
    ItemDefinition worldHead(GeyserPlayer player, String id, @Nullable ResolvableProfile profile) {
        if (profile == null || !player.clientPackLoaded()) {
            return null;
        }
        ItemDefinition viewer = this.worldViewers.get(id);
        if (viewer != null && player.headModelsLoaded() && player.viewerPackLoaded() && GeyserPlayerHeads.isViewer(player.session(), profile)) {
            return viewer;
        }
        Skin skin = this.fromProfile(profile);
        return skin != null && skin.available(player) ? skin.models().get(id) : null;
    }

    @Nullable
    Skin resolve(GeyserPlayer player, ItemDefinition original, GeyserItemStack stack) {
        boolean heldOnly = this.heldViewers.containsKey(original.getIdentifier());
        if (heldOnly && !player.headModelsLoaded()) {
            return null;
        }
        ResolvableProfile profile = stack.getComponent(DataComponentTypes.PROFILE);
        Skin skin = GeyserPlayerHeads.isCustomSkull(original.getIdentifier()) ? this.bySkull.get(original) : this.fromProfile(profile);
        if ((!this.viewerModels.isEmpty() || !this.heldViewers.isEmpty()) && player.headModelsLoaded() && GeyserPlayerHeads.isViewer(player.session(), profile)) {
            return skin == null ? VIEWER : new Skin(skin.skull(), skin.models(), skin.source(), true, skin.display());
        }
        // 仅手持换肤的物品已有独立 GUI 外观，不能替换成原生立体头颅。
        return heldOnly && skin != null && !skin.available(player) ? null : skin;
    }

    enum View {
        SLOT, SELECTED_SLOT, EQUIPMENT
    }

    @Nullable
    ItemDefinition display(
            @Nullable Skin skin,
            GeyserPlayer player,
            GeyserItemRuntime runtime,
            GeyserItemStack stack,
            @Nullable DataComponents components,
            boolean selected,
            View view
    ) {
        boolean equipment = view == View.EQUIPMENT;
        if (equipment && !player.headModelsLoaded()) {
            return null;
        }
        ItemDefinition fallback = !equipment && skin != null && skin.source() == MaterialSource.GEYSER && player.skullPackLoaded() ? skin.skull() : null;
        boolean collected = skin != null && skin.available(player);
        boolean viewer = skin != null && skin.viewer();
        boolean hand = view != View.SLOT && player.headModelsLoaded();
        if (!viewer && !collected && !(hand && this.hasHeldFallbacks())) {
            return fallback;
        }
        ItemDefinition model = runtime.headModel(stack, components, selected);
        if (model == null) {
            return fallback;
        }
        String id = model.getIdentifier();
        if (this.heldViewers.containsKey(id)) {
            if (!player.headModelsLoaded()) {
                return null;
            }
            if (viewer && player.viewerPackLoaded()) {
                return this.heldViewers.get(id);
            }
            return collected ? skin.models().get(id) : null;
        }
        if (equipment && !this.heldFallbacks.containsKey(id)) {
            return null;
        }
        if (hand) {
            fallback = this.heldFallbacks.getOrDefault(id, fallback);
        }
        // 本人包覆盖主包的 Steve 贴图。缺少本人包时优先使用已登记的同款皮肤模型。
        if (viewer && this.viewerModels.contains(id)) {
            if (player.viewerPackLoaded()) {
                return model;
            }
            fallback = model;
        }
        return collected ? skin.models().getOrDefault(id, fallback) : fallback;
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

    record Plan(
            Map<String, Model> models,
            Map<String, String> worldViewers,
            Map<String, MaterialSource> sources,
            PlayerHeadList players,
            Map<String, String> displayModels,
            Map<String, Integer> displaySkins
    ) {
        static final Plan EMPTY = new Plan(
                Map.of(),
                Map.of(),
                Map.of(),
                PlayerHeadList.EMPTY,
                Map.of(),
                Map.of()
        );

        private Skin skin(ItemMappings mappings, String hash, Map<String, ItemDefinition> items) {
            Integer index = this.displaySkins.get(hash);
            DisplaySkin display = index == null ? null : new DisplaySkin(index, this.players.models().get(hash));
            return new Skin(skull(mappings, hash), items, this.sources.get(hash), false, display);
        }
    }

    record Model(boolean viewer, Map<String, String> skins, @Nullable String heldViewer, @Nullable String heldFallback) {
    }

    record DisplaySkin(int index, Set<String> models) {
    }

    record Skin(@Nullable ItemDefinition skull, Map<String, ItemDefinition> models, MaterialSource source, boolean viewer, @Nullable DisplaySkin display) {
        boolean available(GeyserPlayer player) {
            return !this.models.isEmpty() && this.sourceAvailable(player);
        }

        boolean sourceAvailable(GeyserPlayer player) {
            return switch (this.source) {
                case GEYSER -> player.skullPackLoaded() && player.clientPackLoaded();
                case SHARED -> player.headModelsLoaded();
                case UNAVAILABLE -> false;
            };
        }
    }
}
