package net.momirealms.craftengine.core.pack.bedrock;

import com.google.common.jimfs.Configuration;
import com.google.common.jimfs.Jimfs;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.bedrock.BedrockPackLayout;
import net.momirealms.craftengine.bedrock.BedrockPlayerPack;
import net.momirealms.craftengine.bedrock.RegistrationPlanKind;
import net.momirealms.craftengine.bedrock.text.FontData;
import net.momirealms.craftengine.core.pack.bedrock.block.BedrockBlockDefinitions;
import net.momirealms.craftengine.core.pack.bedrock.block.BedrockWorldBlocks;
import net.momirealms.craftengine.core.pack.bedrock.block.BlockRegistrationPlanWriter;
import net.momirealms.craftengine.core.pack.bedrock.block.WorldBlockPlan;
import net.momirealms.craftengine.core.pack.bedrock.font.BedrockFontGenerator;
import net.momirealms.craftengine.core.pack.bedrock.gui.BedrockGuiGenerator;
import net.momirealms.craftengine.core.pack.bedrock.gui.BedrockTitleLayers;
import net.momirealms.craftengine.core.pack.bedrock.hud.BetterHudPack;
import net.momirealms.craftengine.core.pack.bedrock.item.BedrockItemResourceGenerator;
import net.momirealms.craftengine.core.pack.bedrock.item.ItemRegistrationPlanWriter;
import net.momirealms.craftengine.core.pack.bedrock.item.display.BedrockItemDisplayGenerator;
import net.momirealms.craftengine.core.pack.bedrock.model.JavaModelResources;
import net.momirealms.craftengine.core.pack.bedrock.model.NativeModelAssets;
import net.momirealms.craftengine.core.pack.bedrock.model.NativeModelSource;
import net.momirealms.craftengine.core.pack.bedrock.output.BedrockItemAssets;
import net.momirealms.craftengine.core.pack.bedrock.output.BedrockPackOutput;
import net.momirealms.craftengine.core.pack.bedrock.sound.BedrockSounds;
import net.momirealms.craftengine.core.pack.bedrock.texture.BedrockTerrainAtlas;
import net.momirealms.craftengine.core.pack.bedrock.texture.PlayerHeadSkins;
import net.momirealms.craftengine.core.pack.bedrock.texture.vanilla.BedrockVanillaTextures;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.MinecraftVersion;
import net.momirealms.craftengine.core.util.VersionHelper;

import java.io.IOException;
import java.nio.file.FileSystem;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

public final class BedrockPackGenerator {

    private BedrockPackGenerator() {
    }

    @FunctionalInterface
    public interface Planner {
        BedrockPackPlan prepare(JavaModelResources models) throws IOException;
    }

    public static void generate(
            Path source,
            Path vanilla,
            MinecraftVersion version,
            Planner planner,
            Path output,
            boolean obfuscation,
            BetterHudPack.Assets betterHud
    ) throws IOException {
        boolean protection = obfuscation && VersionHelper.PREMIUM;
        try (FileSystem fileSystem = Jimfs.newFileSystem(Configuration.forCurrentPlatform())) {
            BedrockPackOutput target = new BedrockPackOutput(fileSystem, protection);
            try (JavaResourcePack resources = JavaResourcePack.openZip(source, vanilla, version)) {
                List<NativeModelSource> nativeModels = writeItemsAndBlocks(resources, planner, target);
                writeInterface(resources, target.pack(), target.data(), betterHud);
                NativeModelAssets.write(nativeModels, target.pack(), target.data().resolve(BedrockPackLayout.NATIVE_MODELS), Config.bedrockEntities()::dye);
                target.copyIcon(resources);
            }
            target.finish(output, Config.bedrockPackName(), Config.bedrockPackDescription());
        }
    }

    private static void writeInterface(JavaResourcePack resources, Path pack, Path data, BetterHudPack.Assets betterHud) throws IOException {
        BedrockPlayerPack playerPack = Config.bedrockPlayerPack();
        JsonObject playerPackMetadata = new JsonObject();
        playerPackMetadata.addProperty("name", playerPack.name());
        playerPackMetadata.addProperty("description", playerPack.description());
        GsonHelper.writeJsonFile(playerPackMetadata, data.resolve(BedrockPackLayout.PLAYER_PACK));
        JsonObject translations = resources.translations();
        if (!translations.isEmpty()) {
            GsonHelper.writeJsonFile(translations, data.resolve(BedrockPackLayout.TRANSLATIONS));
        }
        FontData fonts = BedrockFontGenerator.write(resources, pack, data.resolve(BedrockPackLayout.FONTS), betterHud.fonts());
        boolean pocketClassicMenus = Config.bedrockPocketClassicMenus();
        BedrockGuiGenerator.write(resources, pack, pocketClassicMenus);
        boolean javaPlayerList = Config.bedrockPlayerListUseJavaLayout();
        BedrockGuiGenerator.writeHud(
                resources,
                pack,
                data,
                fonts,
                javaPlayerList,
                betterHud.pack()
        );
        JsonObject title = new JsonObject();
        title.addProperty(BedrockPackLayout.UI_VERSION, BedrockPackLayout.CURRENT_UI_VERSION);
        if (javaPlayerList) {
            title.addProperty(BedrockPackLayout.JAVA_PLAYER_LIST, true);
            title.addProperty(BedrockPackLayout.PLAYER_LIST_REFRESH_TICKS, Config.bedrockPlayerListRefreshIntervalTicks());
        }
        if (Config.bedrockChatUseJavaLayout() && BedrockTitleLayers.hasImages(pack)) {
            title.addProperty(BedrockPackLayout.CHAT_IMAGES, true);
        }
        JsonObject offsets = new JsonObject();
        Config.bedrockFontVerticalOffsets().forEach((font, offset) -> offsets.addProperty(font.asString(), offset));
        title.add(BedrockPackLayout.TEXT_VERTICAL_OFFSETS, offsets);
        title.addProperty(BedrockPackLayout.FORCE_JAVA_LAYOUT, Config.bedrockTitleUseJavaLayout());
        title.addProperty(BedrockPackLayout.POCKET_CLASSIC_MENUS, pocketClassicMenus);
        GsonHelper.writeJsonFile(title, data.resolve(BedrockPackLayout.TITLE));
    }

    private static BlockInputs writeItems(JavaModelResources models, BedrockPackPlan plan, BedrockPackOutput output) throws IOException {
        Path data = output.data();
        BedrockItemAssets assets = output.createItemAssets();
        BedrockTerrainAtlas atlas = new BedrockTerrainAtlas(assets.textures(), Config.bedrockFlipbook());
        BedrockBlockDefinitions definitions = new BedrockBlockDefinitions(assets.identifiers());
        Path itemPlanPath = data.resolve(RegistrationPlanKind.ITEM.file());
        Files.createDirectories(itemPlanPath.getParent());
        BedrockItemResourceGenerator.Result items = BedrockItemResourceGenerator.write(models, plan.items(), assets, atlas, definitions);
        JsonObject modelDisplays = BedrockItemDisplayGenerator.write(models, items, plan.items(), assets);
        ItemRegistrationPlanWriter.write(
                plan.items(),
                models,
                itemPlanPath,
                items,
                output.plans(),
                output.protection()
        );
        if (!modelDisplays.isEmpty()) {
            GsonHelper.writeJsonFile(modelDisplays, data.resolve(BedrockPackLayout.MODEL_DISPLAYS));
        }
        Map<Key, Integer> elytraVariants = items.elytraVariants();
        if (!elytraVariants.isEmpty()) {
            JsonObject elytra = new JsonObject();
            elytraVariants.forEach((id, variant) -> elytra.addProperty(id.asString(), variant));
            GsonHelper.writeJsonFile(GsonHelper.sortObjectKeys(elytra), data.resolve(BedrockPackLayout.ELYTRA_VARIANTS));
        }
        return new BlockInputs(
                BlockRegistrationPlanWriter.displayBlocks(items),
                atlas,
                definitions,
                plan.blocks(),
                plan.soundReplacements(),
                plan.nativeModels()
        );
    }

    private static List<NativeModelSource> writeItemsAndBlocks(JavaResourcePack resources, Planner planner, BedrockPackOutput output) throws IOException {
        Path pack = output.pack();
        Path data = output.data();
        JavaModelResources models = new JavaModelResources(resources);
        PlayerHeadSkins.writeViewerFallback(models.textures(), pack);
        BlockInputs inputs = writeItems(models, planner.prepare(models), output);
        BedrockWorldBlocks.Result blocks;
        try (BedrockSounds sounds = new BedrockSounds(resources, inputs.soundReplacements())) {
            blocks = BedrockWorldBlocks.write(
                    models,
                    inputs.blocks(),
                    pack,
                    inputs.atlas(),
                    inputs.definitions(),
                    sounds
            );
            JsonObject playback = new JsonObject();
            sounds.write(pack, playback);
            if (!playback.isEmpty()) {
                GsonHelper.writeJsonFile(playback, data.resolve(BedrockPackLayout.SOUND_MAPPINGS));
            }
        }
        BlockRegistrationPlanWriter.write(
                inputs.displays(),
                blocks,
                inputs.blocks().customBlocks(),
                data.resolve(RegistrationPlanKind.BLOCK.file()),
                output.plans(),
                output.protection()
        );

        BedrockVanillaTextures.write(resources, pack, inputs.atlas());
        inputs.atlas().finish(pack);
        inputs.definitions().write(pack);
        return inputs.nativeModels();
    }

    private record BlockInputs(
            JsonArray displays,
            BedrockTerrainAtlas atlas,
            BedrockBlockDefinitions definitions,
            WorldBlockPlan blocks,
            Map<Key, Key> soundReplacements,
            List<NativeModelSource> nativeModels
    ) {
    }
}
