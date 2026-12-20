package net.momirealms.craftengine.core.pack.bedrock.item;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.stream.JsonWriter;
import net.momirealms.craftengine.bedrock.RegistrationPlanKind;
import net.momirealms.craftengine.core.entity.display.ItemDisplayContext;
import net.momirealms.craftengine.core.pack.bedrock.item.plan.*;
import net.momirealms.craftengine.core.pack.bedrock.item.visual.BedrockItemDisplayBlocks.DisplayBlock;
import net.momirealms.craftengine.core.pack.bedrock.model.JavaModelResources;
import net.momirealms.craftengine.core.pack.bedrock.output.BedrockRegistrationPlans;
import net.momirealms.craftengine.core.plugin.locale.TranslationManager;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.TreeMap;

import static net.momirealms.craftengine.bedrock.BedrockPackLayout.*;

public final class ItemRegistrationPlanWriter {
    private static final ItemDisplayContext[] VIEWS = ItemDisplayContext.values();
    private static final Key PLAYER_HEAD = Key.minecraft("player_head");

    private ItemRegistrationPlanWriter() {
    }

    public static void write(
            ItemRegistrationPlan plan,
            JavaModelResources models,
            Path file,
            BedrockItemResourceGenerator.Result generatedItems,
            BedrockRegistrationPlans plans,
            boolean protection
    ) throws IOException {
        try (JsonWriter writer = BedrockRegistrationPlans.open(file, RegistrationPlanKind.ITEM)) {
            BedrockRegistrationPlans.begin(writer, RegistrationPlanKind.ITEM);
            writer.name(SOURCE_VERSION).value(models.pack().version().version());
            if (!plan.skullSkinHashes().isEmpty()) {
                writer.name(SKULL_SKIN_HASHES).beginArray();
                for (String hash : plan.skullSkinHashes()) {
                    plans.playerHeads().addFixed(hash);
                    writer.value(hash);
                }
                writer.endArray();
            }
            writer.name(ENTRIES).beginArray();
            appendEntries(
                    writer,
                    plan.explicitItems(),
                    generatedItems,
                    false,
                    plans,
                    protection
            );
            appendEntries(
                    writer,
                    plan.vanillaOverrides(),
                    generatedItems,
                    true,
                    plans,
                    protection
            );
            writer.endArray();
            writer.endObject();
        }
    }

    private static void appendEntries(
            JsonWriter writer,
            List<ResolvedItemBinding> items,
            BedrockItemResourceGenerator.Result generatedItems,
            boolean vanillaModelOverride,
            BedrockRegistrationPlans plans,
            boolean protection
    ) throws IOException {
        for (ResolvedItemBinding entry : items) {
            Key id = entry.bedrockId();
            if (generatedItems.skippedItems().contains(id)) {
                continue;
            }
            JsonObject json = entryToJson(entry, generatedItems.variants().getOrDefault(id, List.of()));
            if (entry.clientItemType().equals(PLAYER_HEAD)) {
                plans.collectHeadModels(json);
                plans.playerHeads().add(entry.itemModel().asString(), json.getAsJsonArray(VARIANTS));
            }
            if (vanillaModelOverride) {
                json.addProperty(VANILLA_MODEL_OVERRIDE, true);
            }
            if (protection) {
                plans.collectItem(json);
            }
            BedrockRegistrationPlans.write(writer, json);
        }
    }

    private static JsonObject entryToJson(ResolvedItemBinding entry, List<GeneratedItemVariant> variants) {
        JsonObject json = new JsonObject();
        json.addProperty(BEDROCK_IDENTIFIER, entry.bedrockId().asString());
        json.addProperty(ITEM_TYPE, entry.clientItemType().asString());
        json.addProperty(MODEL, entry.itemModel().asString());

        if (!entry.clientProperties().components().isEmpty()) {
            JsonObject components = new JsonObject();
            // 显式的 JSON null 表示移除原版组件。
            TreeMap<String, JsonElement> sorted = new TreeMap<>();
            entry.clientProperties().components().forEach((key, value) -> sorted.put(key.asString(), value));
            sorted.forEach(components::add);
            json.add(COMPONENTS, components);
        }

        json.add(VARIANTS, variantsToJson(variants, entry.clientItemType().equals(PLAYER_HEAD)));

        ItemBehaviorDescription.Use use = entry.useBehavior();
        JsonObject useData = new JsonObject();
        useData.addProperty(ANIMATION, use.animation().name());
        useData.addProperty(MAX_DURATION_TICKS, use.maximumDuration().value());
        if (use.chargeDuration() != null) {
            useData.addProperty(CHARGE_DURATION_TICKS, use.chargeDuration().value());
        }
        useData.addProperty(NATIVE_USE_ON_RELEASE, use.nativeUseOnRelease());

        JsonObject behavior = new JsonObject();
        behavior.add(USE, useData);
        if (entry.clientBehavior().placesBlock()) {
            behavior.addProperty(PLACES_BLOCK, true);
        }
        if (entry.trimmableArmor()) {
            behavior.addProperty(TRIMMABLE_ARMOR, true);
        }
        json.add(CLIENT_BEHAVIOR, behavior);
        return json;
    }

    private static JsonArray variantsToJson(List<GeneratedItemVariant> variants, boolean playerHead) {
        // Geyser 按数组顺序分配优先级，靠前的变体优先。
        JsonArray branches = new JsonArray(variants.size());
        Key warnedModel = null;
        for (GeneratedItemVariant variant : variants) {
            JsonObject branch = variantToJson(variant);
            branches.add(branch);
            if (!playerHead) {
                continue;
            }
            ItemDisplayContext view = variant.worldView() == null ? ItemDisplayContext.GUI : variant.worldView();
            ItemBindingRule rule = variant.displayModels().get(view);
            Key model = rule == null ? null : dynamicHead(rule.target());
            if (model == null) {
                continue;
            }
            DisplayBlock display = variant.displayBlock();
            if (display != null && display.headMaterial() != null) {
                branch.addProperty(HEAD_MODEL, model.asString());
            } else if (!model.equals(warnedModel)) {
                TranslationManager.warn("resource_pack.bedrock.item.head_material", model.asString(), variant.id().asString());
                warnedModel = model;
            }
        }
        return branches;
    }

    @Nullable
    private static Key dynamicHead(ItemRenderTarget target) {
        if (target instanceof ItemRenderTarget.Model model) {
            return model.headModel();
        }
        if (target instanceof ItemRenderTarget.Composite composite) {
            for (ItemBindingRule part : composite.parts()) {
                Key id = dynamicHead(part.target());
                if (id != null) {
                    return id;
                }
            }
        }
        return null;
    }

    private static JsonObject variantToJson(GeneratedItemVariant variant) {
        JsonObject json = new JsonObject();
        json.addProperty(BEDROCK_IDENTIFIER, variant.id().asString());
        if (variant.headId() != null) {
            json.addProperty(HEAD_IDENTIFIER, variant.headId().asString());
        }
        if (variant.worldView() != null) {
            json.addProperty(WORLD_VIEW, variant.worldView().name());
        }
        if (!variant.inventoryVisible()) {
            json.addProperty(INVENTORY_VISIBLE, false);
        }
        List<ItemBindingCondition> conditions = variant.conditions();
        if (!conditions.isEmpty()) {
            JsonArray matches = new JsonArray(conditions.size());
            for (ItemBindingCondition condition : conditions) {
                matches.add(conditionToJson(condition));
            }
            json.add(CONDITIONS, matches);
        }
        json.add(RESOURCES, resourcesToJson(variant));
        return json;
    }

    private static JsonObject conditionToJson(ItemBindingCondition condition) {
        JsonObject json = new JsonObject();
        switch (condition) {
            case ItemBindingCondition.BooleanMatch match -> {
                match.property().writeProperty(json);
                json.addProperty(EXPECTED, match.expected());
            }
            case ItemBindingCondition.SelectMatch select -> {
                select.property().writeProperty(json);
                JsonArray values = new JsonArray(select.values().size());
                select.values().forEach(values::add);
                json.add(VALUES, values);
                if (select.negated()) {
                    json.addProperty(NEGATED, true);
                }
            }
            case ItemBindingCondition.NumericRange range -> {
                range.property().writeProperty(json);
                if (range.scale() != 1.0f) {
                    json.addProperty(SCALE, range.scale());
                }
                if (range.minInclusive() != null) {
                    json.addProperty(MIN_INCLUSIVE, range.minInclusive());
                }
                if (range.maxExclusive() != null) {
                    json.addProperty(MAX_EXCLUSIVE, range.maxExclusive());
                }
            }
        }
        return json;
    }

    private static JsonObject resourcesToJson(GeneratedItemVariant variant) {
        JsonObject resources = new JsonObject();
        if (variant.displayBlock() != null) {
            resources.addProperty(DISPLAY_BLOCK, variant.displayBlock().name());
        }
        if (variant.dyeColor() != null) {
            resources.addProperty(DYE_COLOR, variant.dyeColor());
        }
        if (!variant.tintSources().isEmpty()) {
            JsonObject sources = new JsonObject();
            for (ItemDisplayContext view : VIEWS) {
                Integer source = variant.tintSources().get(view);
                if (source != null) {
                    sources.addProperty(view.serializedName(), source);
                }
            }
            resources.add(TINT_SOURCES, sources);
        }
        resources.addProperty(GENERATED, variant.generated());
        return resources;
    }
}
