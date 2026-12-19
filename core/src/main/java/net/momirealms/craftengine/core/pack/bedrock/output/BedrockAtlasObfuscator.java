package net.momirealms.craftengine.core.pack.bedrock.output;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.core.util.GsonHelper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static net.momirealms.craftengine.bedrock.BedrockPackLayout.*;

final class BedrockAtlasObfuscator {
    private BedrockAtlasObfuscator() {
    }

    static Map<String, String> obfuscateItems(Path pack) throws IOException {
        Path atlasFile = pack.resolve(ITEM_TEXTURE_ATLAS);
        if (!Files.exists(atlasFile)) {
            return Map.of();
        }
        JsonObject atlas = GsonHelper.readJsonFromFile(atlasFile).getAsJsonObject();
        JsonObject textures = atlas.getAsJsonObject("texture_data");
        Map<String, String> aliases = BedrockAssetObfuscator.shortNames(textures.keySet(), ID_PREFIX, ID_PREFIX, DYED_ICON_PREFIX);
        if (GsonHelper.replaceStringKeys(textures, aliases)) {
            GsonHelper.writeJsonFile(atlas, atlasFile);
        }
        return aliases;
    }

    static Map<String, String> obfuscateTerrain(Path pack) throws IOException {
        Path atlasFile = pack.resolve(TERRAIN_TEXTURE_ATLAS);
        Path flipbooksFile = pack.resolve(FLIPBOOK_TEXTURES);
        if (!Files.exists(atlasFile)) {
            return Map.of();
        }
        JsonObject atlas = GsonHelper.readJsonFromFile(atlasFile).getAsJsonObject();
        JsonObject textures = atlas.getAsJsonObject("texture_data");
        Map<String, String> aliases = BedrockAssetObfuscator.shortNames(textures.keySet(), PATH_PREFIX, PATH_PREFIX);
        if (!GsonHelper.replaceStringKeys(textures, aliases)) {
            return Map.of();
        }
        GsonHelper.writeJsonFile(atlas, atlasFile);
        if (Files.exists(flipbooksFile)) {
            JsonElement flipbooks = GsonHelper.readJsonFromFile(flipbooksFile);
            boolean changed = false;
            for (JsonElement flipbook : flipbooks.getAsJsonArray()) {
                changed |= GsonHelper.replaceStringValues(flipbook.getAsJsonObject(), "atlas_tile", aliases);
            }
            if (changed) {
                GsonHelper.writeJsonFile(flipbooks, flipbooksFile);
            }
        }
        return aliases;
    }
}
