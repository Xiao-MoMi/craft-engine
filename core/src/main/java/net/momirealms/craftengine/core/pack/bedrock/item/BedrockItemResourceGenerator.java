package net.momirealms.craftengine.core.pack.bedrock.item;

import com.google.gson.JsonObject;
import net.momirealms.craftengine.core.pack.bedrock.BedrockItemAssets;
import net.momirealms.craftengine.bedrock.BedrockPackLayout;
import net.momirealms.craftengine.core.pack.bedrock.block.BedrockBlockDefinitions;
import net.momirealms.craftengine.core.pack.bedrock.item.plan.ItemRegistrationPlan;
import net.momirealms.craftengine.core.pack.bedrock.item.plan.ResolvedItemBinding;
import net.momirealms.craftengine.core.pack.bedrock.item.plan.ItemVariantLimitException;
import net.momirealms.craftengine.core.pack.bedrock.item.render.BedrockItemWriter;
import net.momirealms.craftengine.core.pack.bedrock.item.visual.BedrockItemIconRenderer;
import net.momirealms.craftengine.core.pack.bedrock.item.visual.BedrockItemDisplayBlocks;
import net.momirealms.craftengine.core.pack.bedrock.model.JavaModelResources;
import net.momirealms.craftengine.core.pack.bedrock.texture.BedrockFlipbookSettings;
import net.momirealms.craftengine.core.pack.bedrock.texture.BedrockTerrainAtlas;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.locale.TranslationManager;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.ResourcePackUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static net.momirealms.craftengine.bedrock.BedrockPackLayout.NAMESPACE;

public final class BedrockItemResourceGenerator {
    private BedrockItemResourceGenerator() {
    }

    public static Result write(JavaModelResources resources, ItemRegistrationPlan plan, Path root, BedrockTerrainAtlas atlas, BedrockBlockDefinitions blockDefinitions) throws IOException {
        return write(resources, plan, new BedrockItemAssets(root), atlas, blockDefinitions);
    }

    public static Result write(JavaModelResources resources, ItemRegistrationPlan plan, BedrockItemAssets assets, BedrockTerrainAtlas atlas, BedrockBlockDefinitions blockDefinitions) throws IOException {
        BedrockItemIconRenderer renderer = new BedrockItemIconRenderer(resources);
        BedrockItemWriter itemWriter = new BedrockItemWriter(resources, renderer);
        BedrockItemGenerationContext context = new BedrockItemGenerationContext(assets, atlas, blockDefinitions);

        try (BedrockItemDisplayBlocks displays = context.itemDisplayBlocks()) {
            int limit = Config.bedrockItemMaxVariants();
            Set<Key> skipped = new HashSet<>();
            boolean skippedFlipbook = false;
            Map<Key, List<GeneratedItemVariant>> items = LinkedHashMap.newLinkedHashMap(plan.size());
            for (ResolvedItemBinding entry : plan.explicitItems()) {
                try {
                    items.put(entry.bedrockId(), itemWriter.write(entry, context, limit));
                } catch (ItemVariantLimitException exception) {
                    skipped.add(entry.bedrockId());
                    TranslationManager.warn("resource_pack.bedrock.item.variant_limit", entry.itemId().asString(), entry.itemModel().asString(), Integer.toString(limit));
                } catch (BedrockFlipbookSettings.Oversized exception) {
                    skippedFlipbook = true;
                    skipped.add(entry.bedrockId());
                    TranslationManager.warn("resource_pack.bedrock.flipbook.skipped", entry.itemId().asString(), exception.getMessage());
                } catch (IOException | RuntimeException exception) {
                    throw new IOException("Failed to generate item resources for " + entry.itemModel() + " at " + ResourcePackUtils.itemDefinitionPath(entry.itemModel()) + ": " + exception.getMessage(), exception);
                }
            }
            for (ResolvedItemBinding entry : plan.vanillaOverrides()) {
                try {
                    items.put(entry.bedrockId(), itemWriter.write(entry, context, limit));
                } catch (ItemVariantLimitException exception) {
                    skipped.add(entry.bedrockId());
                    TranslationManager.warn("resource_pack.bedrock.item.variant_limit", entry.itemId().asString(), entry.itemModel().asString(), Integer.toString(limit));
                } catch (BedrockFlipbookSettings.Oversized exception) {
                    skippedFlipbook = true;
                    skipped.add(entry.bedrockId());
                    TranslationManager.warn("resource_pack.bedrock.flipbook.skipped", entry.itemId().asString(), exception.getMessage());
                } catch (IOException | RuntimeException exception) {
                    TranslationManager.warn("resource_pack.bedrock.item.variant_skipped", entry.bedrockId().asString(), entry.itemModel().asString(),
                            ResourcePackUtils.itemDefinitionPath(entry.itemModel()), exception.getLocalizedMessage());
                }
            }

            writeSharedResources(context, items);
            Set<String> usedDisplays = null;
            if (skippedFlipbook) {
                usedDisplays = new HashSet<>();
                for (List<GeneratedItemVariant> variants : items.values()) {
                    for (GeneratedItemVariant variant : variants) {
                        if (variant.displayBlock() != null) {
                            usedDisplays.add(variant.displayBlock().name());
                        }
                    }
                }
            }
            return new Result(items, context.elytraEquipment().variants(), displays.finish(usedDisplays), Set.copyOf(skipped));
        }
    }

    private static void writeSharedResources(BedrockItemGenerationContext context, Map<Key, List<GeneratedItemVariant>> items) throws IOException {
        Path root = context.root();
        // 所有变体生成后，将图标及其染色遮罩的纹理路径汇总到 textures/item_texture.json
        writeItemAtlas(context, items);
        context.playerAnimations().write(root);
        context.animalEquipment().write(root);
        context.elytraEquipment().write(root);
    }

    private static void writeItemAtlas(BedrockItemGenerationContext context, Map<Key, List<GeneratedItemVariant>> items) throws IOException {
        JsonObject icons = new JsonObject();
        for (List<GeneratedItemVariant> variants : items.values()) {
            for (GeneratedItemVariant variant : variants) {
                if (variant.iconTexture() != null) {
                    JsonObject icon = new JsonObject();
                    icon.addProperty("textures", variant.iconTexture());
                    icons.add(variant.id().asString(), icon);
                    if (variant.dyeColor() != null) {
                        JsonObject mask = new JsonObject();
                        mask.addProperty("textures", context.assets().textures().dyedMask(variant.id()));
                        icons.add(BedrockPackLayout.dyedIconKey(variant.id().asString()), mask);
                    }
                }
            }
        }
        JsonObject atlas = new JsonObject();
        atlas.addProperty("resource_pack_name", NAMESPACE);
        atlas.addProperty("texture_name", "atlas.items");
        atlas.add("texture_data", icons);
        Path output = context.root().resolve(BedrockPackLayout.ITEM_TEXTURE_ATLAS);
        Files.createDirectories(output.getParent());
        GsonHelper.writeJsonFile(GsonHelper.sortObjectKeys(atlas), output);
    }

    public record Result(Map<Key, List<GeneratedItemVariant>> variants, Map<Key, Integer> elytraVariants, Map<String, String> displayGeometryAliases, Set<Key> skippedItems) {
        public Result(Map<Key, List<GeneratedItemVariant>> variants, Map<Key, Integer> elytraVariants, Map<String, String> displayGeometryAliases) {
            this(variants, elytraVariants, displayGeometryAliases, Set.of());
        }

        public Result(Map<Key, List<GeneratedItemVariant>> variants, Map<Key, Integer> elytraVariants) {
            this(variants, elytraVariants, Map.of());
        }
    }
}
