package net.momirealms.craftengine.core.pack.bedrock.item;

import com.google.gson.JsonObject;
import net.momirealms.craftengine.bedrock.BedrockPackLayout;
import net.momirealms.craftengine.core.pack.bedrock.BedrockItemAssets;
import net.momirealms.craftengine.core.pack.bedrock.JavaResourcePack;
import net.momirealms.craftengine.core.pack.bedrock.block.BedrockBlockDefinitions;
import net.momirealms.craftengine.core.pack.bedrock.item.plan.ItemRegistrationPlan;
import net.momirealms.craftengine.core.pack.bedrock.item.plan.ItemVariantLimitException;
import net.momirealms.craftengine.core.pack.bedrock.item.plan.ResolvedItemBinding;
import net.momirealms.craftengine.core.pack.bedrock.item.render.BedrockItemWriter;
import net.momirealms.craftengine.core.pack.bedrock.item.visual.BedrockItemDisplayBlocks;
import net.momirealms.craftengine.core.pack.bedrock.item.visual.BedrockItemIconRenderer;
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
import java.util.*;

import static net.momirealms.craftengine.bedrock.BedrockPackLayout.NAMESPACE;

public final class BedrockItemResourceGenerator {
    private final BedrockItemWriter writer;
    private final BedrockItemGenerationContext context;
    private final int limit = Config.bedrockItemMaxVariants();
    private final Set<Key> skipped = new HashSet<>();
    private final Map<Key, List<GeneratedItemVariant>> items;
    private boolean discardedDisplays;

    private BedrockItemResourceGenerator(JavaModelResources resources, BedrockItemGenerationContext context, int size) {
        this.writer = new BedrockItemWriter(resources, new BedrockItemIconRenderer(resources));
        this.context = context;
        this.items = LinkedHashMap.newLinkedHashMap(size);
    }

    public static Result write(JavaModelResources resources, ItemRegistrationPlan plan, Path root, BedrockTerrainAtlas atlas, BedrockBlockDefinitions blockDefinitions) throws IOException {
        return write(resources, plan, new BedrockItemAssets(root), atlas, blockDefinitions);
    }

    public static Result write(JavaModelResources resources, ItemRegistrationPlan plan, BedrockItemAssets assets, BedrockTerrainAtlas atlas, BedrockBlockDefinitions blockDefinitions) throws IOException {
        BedrockItemGenerationContext context = new BedrockItemGenerationContext(assets, atlas, blockDefinitions);
        try (BedrockItemDisplayBlocks displays = context.itemDisplayBlocks()) {
            BedrockItemResourceGenerator generator = new BedrockItemResourceGenerator(resources, context, plan.size());
            generator.writeItems(plan.explicitItems(), false);
            generator.writeItems(plan.vanillaOverrides(), true);
            writeSharedResources(context, generator.items);
            Map<String, String> aliases = displays.finish(generator.discardedDisplays ? generator.usedDisplays() : null);
            return new Result(generator.items, context.elytraEquipment().variants(), aliases, Set.copyOf(generator.skipped));
        }
    }

    private Set<String> usedDisplays() {
        Set<String> used = new HashSet<>();
        for (List<GeneratedItemVariant> variants : this.items.values()) {
            for (GeneratedItemVariant variant : variants) {
                if (variant.displayBlock() != null) {
                    used.add(variant.displayBlock().name());
                }
            }
        }
        return used;
    }

    private void writeItems(List<ResolvedItemBinding> entries, boolean vanilla) throws IOException {
        for (ResolvedItemBinding entry : entries) {
            Key id = entry.bedrockId();
            try {
                this.items.put(id, this.writer.write(entry, this.context, this.limit));
            } catch (ItemVariantLimitException exception) {
                this.skipped.add(id);
                TranslationManager.warn("resource_pack.bedrock.item.variant_limit", entry.itemId().asString(), entry.itemModel().asString(), Integer.toString(this.limit));
            } catch (BedrockFlipbookSettings.Oversized exception) {
                this.discardedDisplays = true;
                this.skipped.add(id);
                TranslationManager.warn("resource_pack.bedrock.flipbook.skipped", entry.itemId().asString(), exception.getMessage());
            } catch (JavaResourcePack.MissingModel exception) {
                this.skipped.add(id);
                TranslationManager.warn("resource_pack.bedrock.item.missing_model", entry.itemId().asString(), ResourcePackUtils.itemDefinitionPath(entry.itemModel()), exception.path());
            } catch (IOException | RuntimeException exception) {
                String path = ResourcePackUtils.itemDefinitionPath(entry.itemModel());
                if (!vanilla) {
                    throw new IOException("Failed to generate item resources for " + entry.itemModel() + " at " + path + ": " + exception.getMessage(), exception);
                }
                TranslationManager.warn("resource_pack.bedrock.item.variant_skipped", id.asString(), entry.itemModel().asString(), path, exception.getLocalizedMessage());
            }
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
