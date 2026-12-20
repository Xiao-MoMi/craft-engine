package net.momirealms.craftengine.core.pack.bedrock.block;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.stream.JsonWriter;
import net.momirealms.craftengine.bedrock.RegistrationPlanKind;
import net.momirealms.craftengine.core.pack.bedrock.item.BedrockItemResourceGenerator;
import net.momirealms.craftengine.core.pack.bedrock.item.GeneratedItemVariant;
import net.momirealms.craftengine.core.pack.bedrock.item.visual.BedrockItemDisplayBlocks.DisplayBlock;
import net.momirealms.craftengine.core.pack.bedrock.output.BedrockRegistrationPlans;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static net.momirealms.craftengine.bedrock.BedrockPackLayout.*;

public final class BlockRegistrationPlanWriter {

    private BlockRegistrationPlanWriter() {
    }

    public static JsonArray displayBlocks(BedrockItemResourceGenerator.Result items) {
        JsonArray displays = new JsonArray();
        for (DisplayBlock block : collectDisplayBlocks(items)) {
            displays.add(displayBlockToJson(block, items.displayGeometryAliases()));
        }
        return displays;
    }

    public static void write(JsonArray displays, BedrockWorldBlocks.Result generatedBlocks, List<WorldBlockSource> worldBlocks, Path file, BedrockRegistrationPlans plans, boolean protection) throws IOException {
        try (JsonWriter writer = BedrockRegistrationPlans.open(file, RegistrationPlanKind.BLOCK)) {
            BedrockRegistrationPlans.begin(writer, RegistrationPlanKind.BLOCK);
            writeStateMappings(writer, worldBlocks);
            writer.name(ENTRIES).beginArray();
            writeEntries(writer, displays, plans, protection);
            writeEntries(writer, generatedBlocks.customBlocks(), plans, protection);
            writer.endArray();
            if (!generatedBlocks.vanillaOverrides().isEmpty()) {
                writer.name(VANILLA_OVERRIDES).beginArray();
                writeEntries(writer, generatedBlocks.vanillaOverrides(), plans, protection);
                writer.endArray();
            }
            writer.endObject();
        }
    }

    private static void writeEntries(JsonWriter writer, JsonArray entries, BedrockRegistrationPlans plans, boolean protection) throws IOException {
        for (JsonElement entry : entries) {
            plans.collectBlock(entry.getAsJsonObject(), protection);
            BedrockRegistrationPlans.write(writer, entry);
        }
    }

    private static void writeStateMappings(JsonWriter writer, List<WorldBlockSource> sources) throws IOException {
        Map<String, JsonArray> mappings = new TreeMap<>();
        for (WorldBlockSource source : sources) {
            if (source.visual() == null) {
                continue;
            }
            String visualState = source.visual().getAsString();
            mappings.computeIfAbsent(visualState, ignored -> new JsonArray()).add(source.serverStateId());
        }
        if (!mappings.isEmpty()) {
            writer.name(WORLD_STATE_MAPPINGS).beginObject();
            for (Map.Entry<String, JsonArray> entry : mappings.entrySet()) {
                BedrockRegistrationPlans.write(writer.name(entry.getKey()), entry.getValue());
            }
            writer.endObject();
        }
    }

    private static Collection<DisplayBlock> collectDisplayBlocks(BedrockItemResourceGenerator.Result generatedItems) {
        // 多个物品变体可以引用同名展示方块。保留首次出现的定义，按名称排序以稳定输出。
        Map<String, DisplayBlock> blocksByName = new TreeMap<>();
        for (List<GeneratedItemVariant> variants : generatedItems.variants().values()) {
            for (GeneratedItemVariant variant : variants) {
                DisplayBlock block = variant.displayBlock();
                if (block != null) {
                    blocksByName.putIfAbsent(block.name(), block);
                }
            }
        }
        return blocksByName.values();
    }

    private static JsonObject displayBlockToJson(DisplayBlock block, Map<String, String> geometryAliases) {
        JsonObject entry = new JsonObject();
        entry.addProperty(NAME, block.name());
        entry.addProperty(GEOMETRY, geometryAliases.getOrDefault(block.geometry(), block.geometry()));
        JsonObject materials = new JsonObject();
        block.materials().forEach(materials::addProperty);
        entry.add(MATERIALS, materials);
        if (block.headMaterial() != null) {
            entry.addProperty(HEAD_MATERIAL, block.headMaterial());
        }
        return entry;
    }
}
