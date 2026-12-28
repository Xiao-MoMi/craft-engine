package net.momirealms.craftengine.bedrock.geyser.item;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.bedrock.BedrockTintSource;
import net.momirealms.craftengine.bedrock.geyser.CraftEngineGeyserExtension;
import net.momirealms.craftengine.bedrock.geyser.entity.GeyserPropertyRegistration;
import net.momirealms.craftengine.bedrock.geyser.item.GeyserItemRegistrationAdapter.ConvertedItem;
import net.momirealms.craftengine.bedrock.geyser.item.GeyserItemRegistrationAdapter.ConvertedVariant;
import net.momirealms.craftengine.bedrock.geyser.item.component.GeyserItemComponentPatch;
import net.momirealms.craftengine.bedrock.geyser.item.component.GeyserItemComponentPatchCache;
import net.momirealms.craftengine.bedrock.geyser.item.component.GeyserItemComponentPatcher;
import net.momirealms.craftengine.bedrock.geyser.item.component.GeyserItemText;
import net.momirealms.craftengine.bedrock.geyser.locale.GeyserTranslationManager;
import net.momirealms.craftengine.bedrock.geyser.pack.GeyserExtensionData;
import net.momirealms.craftengine.bedrock.geyser.pack.GeyserHeadModels;
import net.momirealms.craftengine.bedrock.geyser.pack.GeyserRegistrationPlan;
import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayer;
import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayerManager;
import org.cloudburstmc.protocol.bedrock.data.inventory.CreativeItemCategory;
import org.geysermc.geyser.api.entity.property.type.GeyserIntEntityProperty;
import org.geysermc.geyser.api.event.lifecycle.GeyserDefineCustomItemsEvent;
import org.geysermc.geyser.api.event.lifecycle.GeyserDefineEntityPropertiesEvent;
import org.geysermc.geyser.api.item.custom.v2.CustomItemDefinition;
import org.geysermc.geyser.api.item.custom.v2.component.geyser.GeyserBlockPlacer;
import org.geysermc.geyser.api.item.custom.v2.component.geyser.GeyserItemDataComponents;
import org.geysermc.geyser.api.util.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import static net.momirealms.craftengine.bedrock.BedrockPackLayout.*;

public final class GeyserItemManager {
    private final CraftEngineGeyserExtension extension;
    private final Map<String, Boolean> blockIconsByItem = new HashMap<>();
    private final GeyserWorldItemViews worldItemViews = new GeyserWorldItemViews();
    private GeyserItemBindingPlan bindingPlan;
    private GeyserItemBindingPlan tooltipPlan;
    private Map<String, CreativeItemCategory> creativeVariants = Map.of();
    private GeyserItemComponentPatchCache componentPatches;
    private GeyserDyeProperties mainHandDye;
    private GeyserDyeProperties offHandDye;
    private GeyserDyeProperties mainHandThirdDye;
    private GeyserDyeProperties offHandThirdDye;
    private GeyserDyeProperties headDye;
    private boolean hasDyedItems;
    private boolean shelfViews;
    private boolean entityViews;
    private Map<String, Integer> elytraVariants = Map.of();
    private GeyserIntEntityProperty elytraProperty;

    public GeyserItemManager(CraftEngineGeyserExtension extension) {
        this.extension = extension;
    }

    public void registerItems(GeyserRegistrationPlan plan, @Nullable JsonObject elytraPlan, GeyserDefineCustomItemsEvent event) {
        this.clearRegistrations();
        this.extension.blockManager().clearBlockItems();
        GeyserHeadModels headModels = plan.headModels();
        GeyserItemRegistrationAdapter adapter = new GeyserItemRegistrationAdapter(plan.sourceVersion(), headModels);
        Registration registration = new Registration(event, elytraPlan);
        plan.forEachEntry((value, override) -> {
            if (!value.isJsonObject()) {
                registration.failed++;
                GeyserTranslationManager.error("item.register_failed", value, "?", "?");
                return;
            }
            JsonObject entry = value.getAsJsonObject();
            try {
                ConvertedItem item = adapter.convert(entry, this.extension.blockManager().displayBlocks());
                registration.skipped += item.skipped();
                registration.failed += item.failed();
                for (ConvertedVariant variant : item.variants()) {
                    this.registerVariant(item, variant, registration);
                }
            } catch (UnsupportedOperationException exception) {
                registration.skipped++;
                GeyserTranslationManager.warn("item.skipped", entry.get(BEDROCK_IDENTIFIER), entry.get(MODEL), exception.getMessage());
            } catch (RuntimeException exception) {
                registration.failed++;
                GeyserTranslationManager.error("item.register_failed", exception, entry.get(BEDROCK_IDENTIFIER), entry.get(ITEM_TYPE), entry.get(MODEL));
            }
        });
        if (!registration.patches.isEmpty() || !registration.itemText.isEmpty()) {
            this.componentPatches = new GeyserItemComponentPatchCache(registration.patches, registration.itemText);
        }
        Map<String, GeyserHeadItemViews.Model> models = this.registerHeadModels(registration, headModels);
        GeyserHeadItemViews.Plan views = new GeyserHeadItemViews.Plan(
                models,
                registration.worldViewers,
                headModels.sources(),
                plan.playerHeads(),
                headModels.displayModels(),
                headModels.displaySkins()
        );
        this.bindingPlan = new GeyserItemBindingPlan(registration.contextualItems, registration.headIdentifiers, registration.tintSources, views);
        this.elytraVariants = Map.copyOf(registration.elytraVariants);
        this.creativeVariants = Map.copyOf(registration.creativeVariants);
        GeyserTranslationManager.info("item.registered", registration.registered, registration.skipped, registration.failed);
    }

    private void registerVariant(ConvertedItem item, ConvertedVariant variant, Registration registration) {
        CustomItemDefinition definition = variant.definition();
        String primaryId = definition.bedrockIdentifier().toString();
        try {
            boolean inventory = variant.worldView() == null;
            Integer elytra = registration.elytra(primaryId);
            Integer headElytra = variant.head() == null ? null : registration.elytra(variant.head().bedrockIdentifier().toString());
            GeyserItemTints tints = variant.tintSources().isEmpty() ? null : GeyserItemTints.from(variant.tintSources());
            this.registerDefinition(item, definition, registration, inventory, elytra);
            if (variant.headModel() != null || variant.heldHead() != null) {
                registration.headModels.put(primaryId, variant);
            }
            this.shelfViews |= "ON_SHELF".equals(variant.worldView());
            this.entityViews |= "GROUND".equals(variant.worldView()) || "FIXED".equals(variant.worldView());
            if (variant.creativeCategory() != null) {
                registration.creativeVariants.put(primaryId, variant.creativeCategory());
            }
            if (tints != null) {
                registration.tintSources.put(primaryId, tints);
                this.hasDyedItems |= variant.tintSources().values().stream().anyMatch(BedrockTintSource::isDynamic);
            }
            if (variant.head() != null) {
                definition = variant.head();
                this.registerDefinition(item, definition, registration, inventory, headElytra);
                registration.headIdentifiers.put(primaryId, definition.bedrockIdentifier().toString());
            }
        } catch (RuntimeException exception) {
            registration.failed++;
            if (definition == variant.head()) {
                exception = new IllegalStateException("Primary item " + primaryId + " already registered, head registration failed", exception);
            }
            GeyserTranslationManager.error("item.register_failed", exception, definition.bedrockIdentifier(), item.itemType(), definition.model());
        }
    }

    private Map<String, GeyserHeadItemViews.Model> registerHeadModels(Registration registration, GeyserHeadModels headModels) {
        if (registration.headModels.isEmpty()) {
            return Map.of();
        }
        Map<String, String> blocks = this.extension.blockManager().displayBlocks();
        Map<String, GeyserHeadItemViews.Model> models = new HashMap<>();
        Map<String, GeyserHeadItemViews.Model> byModel = new HashMap<>();
        Map<GeyserHeldHead, GeyserHeadItemViews.Model> held = new HashMap<>();
        Map<String, String> itemsByBlock = new HashMap<>();
        for (ConvertedVariant variant : registration.headModels.values()) {
            if (variant.heldHead() != null) {
                held.computeIfAbsent(variant.heldHead(), template -> this.registerHeldModel(registration, headModels, variant));
                continue;
            }
            String modelId = variant.headModel();
            if (byModel.containsKey(modelId)) {
                continue;
            }
            String viewer = headModels.viewerBlock(modelId);
            Map<String, String> collected = headModels.collectedBlocks().getOrDefault(modelId, Map.of());
            Map<String, String> skins = HashMap.newHashMap(collected.size());
            for (Map.Entry<String, String> skin : collected.entrySet()) {
                String item = this.registerDisplayHead(registration, itemsByBlock, skin.getValue(), modelId);
                if (item != null) {
                    skins.put(skin.getKey(), item);
                }
            }
            byModel.put(modelId, new GeyserHeadItemViews.Model(viewer != null && blocks.containsKey(viewer), skins, null, null));
        }
        registration.headModels.forEach((id, variant) -> {
            String model = variant.headModel();
            models.put(id, variant.heldHead() == null ? byModel.get(model) : held.get(variant.heldHead()));
            if (variant.worldView() != null) {
                String viewer = this.registerDisplayHead(registration, itemsByBlock, headModels.viewerBlock(model), model);
                registration.worldViewers.put(id, viewer);
            }
        });
        return models;
    }

    private GeyserHeadItemViews.Model registerHeldModel(Registration registration, GeyserHeadModels heads, ConvertedVariant variant) {
        GeyserHeldHead template = variant.heldHead();
        Map<String, String> textures = heads.heldTextures(template.model());
        Map<String, String> blocks = this.extension.blockManager().displayBlocks();
        Map<String, String> collected = template.dynamicGui() ? heads.collectedBlocks().getOrDefault(variant.headModel(), Map.of()) : Map.of();
        Map<String, String> skins = HashMap.newHashMap(textures.size());
        for (Map.Entry<String, String> skin : textures.entrySet()) {
            String block = template.dynamicGui() ? blocks.get(collected.get(skin.getKey())) : null;
            if (template.dynamicGui() && block == null) {
                continue;
            }
            String item = this.registerHeldItem(registration, heads, template, block, skin.getValue());
            if (item != null) {
                skins.put(skin.getKey(), item);
            }
        }
        // GUI 可换肤时主 ID 已使用本人贴图；仅手持可换肤时主 ID 保持静态。
        if (template.dynamicGui()) {
            String fallback = this.registerHeldItem(registration, heads, template, null, null);
            return new GeyserHeadItemViews.Model(blocks.containsKey(heads.viewerBlock(variant.headModel())), skins, null, fallback);
        }
        String viewer = this.registerHeldItem(registration, heads, template, null, VIEWER_HEAD_TEXTURE);
        return new GeyserHeadItemViews.Model(false, skins, viewer, null);
    }

    @Nullable
    private String registerHeldItem(Registration registration, GeyserHeadModels heads, GeyserHeldHead template, @Nullable String block, @Nullable String texture) {
        String index = Integer.toString(registration.nextHeldHead++, 36);
        String item = "ce:held/" + index;
        Identifier playerHead = Identifier.of(GeyserPlayerHeads.PLAYER_HEAD);
        try {
            CustomItemDefinition definition = GeyserItemRegistrationAdapter.heldHead(Identifier.of(item), template.resources(), block, this.extension.blockManager().displayBlocks());
            registration.event.register(playerHead, definition);
            GeyserBlockPlacer placer = definition.components().get(GeyserItemDataComponents.BLOCK_PLACER);
            this.blockIconsByItem.put(item, placer != null && placer.useBlockIcon());
        } catch (RuntimeException exception) {
            registration.failed++;
            GeyserTranslationManager.error("item.register_failed", exception, item, playerHead, template.model());
            return null;
        }
        registration.registered++;
        heads.textures().put("attachables/ce/h" + index + ".json", template.attachable(item, texture));
        return item;
    }

    @Nullable
    private String registerDisplayHead(Registration registration, Map<String, String> itemsByBlock, @Nullable String name, String model) {
        String block = name == null ? null : this.extension.blockManager().displayBlocks().get(name);
        if (block == null) {
            return null;
        }
        String item = itemsByBlock.get(block);
        if (item != null) {
            return item;
        }
        item = "ce:head/" + name;
        Identifier playerHead = Identifier.of(GeyserPlayerHeads.PLAYER_HEAD);
        try {
            registration.event.register(playerHead, GeyserItemRegistrationAdapter.displayHead(Identifier.of(item), Identifier.of(block)));
        } catch (RuntimeException exception) {
            registration.failed++;
            GeyserTranslationManager.error("item.register_failed", exception, item, playerHead, model);
            return null;
        }
        registration.registered++;
        this.blockIconsByItem.put(item, true);
        itemsByBlock.put(block, item);
        return item;
    }

    private void registerDefinition(ConvertedItem item, CustomItemDefinition definition, Registration registration, boolean inventory, @Nullable Integer elytraVariant) {
        String identifier = definition.bedrockIdentifier().toString();
        registration.event.register(item.itemType(), definition);
        registration.registered++;
        GeyserBlockPlacer placer = definition.components().get(GeyserItemDataComponents.BLOCK_PLACER);
        this.blockIconsByItem.put(identifier, inventory && placer != null && placer.useBlockIcon());
        if (elytraVariant != null) {
            registration.elytraVariants.put(identifier, elytraVariant);
        }
        this.hasDyedItems |= definition.bedrockOptions().defaultDyeableColor() != null;
        if (item.placesBlock()) {
            this.extension.blockManager().registerBlockItem(identifier);
        }
        if (item.contextual()) {
            registration.contextualItems.put(identifier, definition);
        }
        if (item.componentPatch() != null) {
            registration.patches.put(identifier, item.componentPatch());
        }
        if (item.text() != null) {
            registration.itemText.put(identifier, item.text());
        }
    }

    public void registerProperties(GeyserDefineEntityPropertiesEvent event) {
        if (this.elytraVariants.isEmpty() && !this.hasDyedItems) {
            return;
        }
        GeyserPropertyRegistration properties = new GeyserPropertyRegistration(event, Identifier.of("minecraft:player"));
        if (!this.elytraVariants.isEmpty()) {
            int max = this.elytraVariants.values().stream().mapToInt(Integer::intValue).max().orElse(0);
            this.elytraProperty = properties.registerInteger(ELYTRA_VARIANT_PROPERTY, 0, max, 0);
        }
        if (this.hasDyedItems) {
            this.mainHandDye = GeyserDyeProperties.register(properties, MAIN_HAND_DYE);
            this.offHandDye = GeyserDyeProperties.register(properties, OFF_HAND_DYE);
            this.mainHandThirdDye = GeyserDyeProperties.register(properties, MAIN_HAND_DYE + "_third");
            this.offHandThirdDye = GeyserDyeProperties.register(properties, OFF_HAND_DYE + "_third");
            this.headDye = GeyserDyeProperties.register(properties, HEAD_DYE);
        }
    }

    public void init(GeyserPlayerManager players) {
        GeyserExtensionData data = this.extension.extensionData();
        if (this.bindingPlan == null && (!data.tooltipStyles().isEmpty() || data.glyphs().hasItemGlyphs())) {
            this.tooltipPlan = new GeyserItemBindingPlan(Map.of(), Map.of(), Map.of(), GeyserHeadItemViews.Plan.EMPTY);
        }
        if (this.shelfViews) {
            this.worldItemViews.installShelf(players);
        } else {
            this.worldItemViews.uninstallShelf();
        }
    }

    public boolean hasEntityViews() {
        return this.entityViews;
    }

    public boolean hasDyedItems() {
        return this.hasDyedItems;
    }

    public GeyserHeldDye initPlayerDye(GeyserPlayer player) {
        if (this.hasDyedItems) {
            return GeyserHeldDye.install(player, this.mainHandDye, this.offHandDye, this.mainHandThirdDye, this.offHandThirdDye, this.headDye);
        }
        return null;
    }

    public GeyserElytraEquipment initPlayerElytra(GeyserPlayer player) {
        return this.elytraProperty == null ? null : new GeyserElytraEquipment(player, this.elytraProperty, this.elytraVariants);
    }

    public GeyserItemComponentPatcher createComponentPatcher(GeyserPlayer player) {
        return this.componentPatches == null ? null : new GeyserItemComponentPatcher(player, this.componentPatches);
    }

    public GeyserItemRuntime initPlayer(GeyserPlayer player) {
        return this.bindingPlan == null ? null : GeyserItemRuntime.install(player, this.bindingPlan);
    }

    @Nullable
    public GeyserItemRuntime initTooltipPlayer(GeyserPlayer player) {
        return this.tooltipPlan == null ? null : GeyserItemRuntime.install(player, this.tooltipPlan);
    }

    public boolean hasSelectedItems() {
        return this.bindingPlan != null && this.bindingPlan.usesSelection;
    }

    public boolean hasDimensionItems() {
        return this.bindingPlan != null && this.bindingPlan.usesDimension;
    }

    @Nullable
    public GeyserCreativeInventory initCreativeInventory(GeyserPlayer player) {
        return this.creativeVariants.isEmpty() ? null : new GeyserCreativeInventory(player, this.creativeVariants, this.extension.logger());
    }

    public boolean hasRegisteredItems() {
        return !this.blockIconsByItem.isEmpty();
    }

    public boolean isRegisteredItem(String identifier) {
        return this.blockIconsByItem.containsKey(identifier);
    }

    public boolean usesBlockIcon(String identifier) {
        return Boolean.TRUE.equals(this.blockIconsByItem.get(identifier));
    }

    public void disable() {
        this.worldItemViews.uninstallShelf();
        this.clearRegistrations();
    }

    private void clearRegistrations() {
        this.blockIconsByItem.clear();
        this.bindingPlan = null;
        this.tooltipPlan = null;
        this.creativeVariants = Map.of();
        this.hasDyedItems = false;
        this.shelfViews = false;
        this.entityViews = false;
        this.elytraVariants = Map.of();
        this.elytraProperty = null;
        this.componentPatches = null;
        this.mainHandDye = null;
        this.offHandDye = null;
        this.mainHandThirdDye = null;
        this.offHandThirdDye = null;
        this.headDye = null;
    }

    private static final class Registration {
        private final Map<String, ConvertedVariant> headModels = new LinkedHashMap<>();
        private final Map<String, String> worldViewers = new HashMap<>();
        private final GeyserDefineCustomItemsEvent event;
        private final JsonObject elytraPlan;
        private final Map<String, Integer> elytraVariants = new HashMap<>();
        private final Map<String, GeyserItemComponentPatch> patches = new HashMap<>();
        private final Map<String, GeyserItemText> itemText = new HashMap<>();
        private final Map<String, GeyserItemTints> tintSources = new HashMap<>();
        private final Map<String, CustomItemDefinition> contextualItems = new HashMap<>();
        private final Map<String, String> headIdentifiers = new HashMap<>();
        private final Map<String, CreativeItemCategory> creativeVariants = new HashMap<>();
        private int registered;
        private int nextHeldHead;
        private int skipped;
        private int failed;

        private Registration(GeyserDefineCustomItemsEvent event, @Nullable JsonObject elytraPlan) {
            this.event = event;
            this.elytraPlan = elytraPlan;
        }

        @Nullable
        private Integer elytra(String identifier) {
            JsonElement value = this.elytraPlan == null ? null : this.elytraPlan.get(identifier);
            return value == null ? null : value.getAsInt();
        }
    }
}
