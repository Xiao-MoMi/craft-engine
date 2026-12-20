package net.momirealms.craftengine.core.pack.bedrock.item;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import net.momirealms.craftengine.bedrock.BedrockPackFiles;
import net.momirealms.craftengine.bedrock.RegistrationPlanKind;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.component.DataComponentKeys;
import net.momirealms.craftengine.core.item.network.ItemModelMappings;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Predicate;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static net.momirealms.craftengine.bedrock.BedrockPackLayout.*;

final class PlayerHeadPlan {
    static final PlayerHeadPlan EMPTY = new PlayerHeadPlan();
    private static final String PLAYER_HEAD = "minecraft:player_head";
    private final Set<String> fixed = new HashSet<>();
    private final Map<String, List<Branch>> models = new HashMap<>();

    private PlayerHeadPlan() {
    }

    Set<String> fixed() {
        return this.fixed;
    }

    @Nullable
    String model(Item item) {
        if (this.models.isEmpty()) {
            return null;
        }
        Object model = item.getExactComponent(DataComponentKeys.ITEM_MODEL);
        List<Branch> branches = this.models.get(model == null ? PLAYER_HEAD : model.toString());
        if (branches == null) {
            return null;
        }
        String candidate = null;
        JsonObject data = null;
        boolean readData = false;
        for (int i = 0; i < branches.size(); i++) {
            Branch branch = branches.get(i);
            if (!readData && !branch.conditions.isEmpty()) {
                data = item.getComponentAsJson(DataComponentKeys.CUSTOM_MODEL_DATA) instanceof JsonObject object ? object : null;
                readData = true;
            }
            if (!branch.matches(data)) {
                continue;
            }
            // 其他条件由 Geyser 判断。只在所有可能命中的分支指向同一动态模型时登记。
            if (branch.model == null || (candidate != null && !candidate.equals(branch.model))) {
                return null;
            }
            candidate = branch.model;
            if (!branch.hasOtherConditions) {
                break;
            }
        }
        return candidate;
    }

    static PlayerHeadPlan read(Path directory, Set<String> allowed) throws IOException {
        if (Files.notExists(directory)) {
            return EMPTY;
        }
        PlayerHeadPlan plan = new PlayerHeadPlan();
        try (DirectoryStream<Path> bundles = Files.newDirectoryStream(directory, "*" + BedrockPackFiles.DATA_EXTENSION)) {
            for (Path bundle : bundles) {
                plan.readBundle(bundle, allowed);
            }
        }
        if (!plan.models.isEmpty()) {
            ItemModelMappings.getMappings().forEach((original, mapped) -> {
                List<Branch> branches = plan.models.get(mapped.asString());
                if (branches != null) {
                    plan.models.putIfAbsent(original.asString(), branches);
                }
            });
        }
        return plan;
    }

    private void readBundle(Path bundle, Set<String> allowed) throws IOException {
        try (ZipFile zip = new ZipFile(bundle.toFile())) {
            ZipEntry items = zip.getEntry(RegistrationPlanKind.ITEM.file());
            if (items == null) {
                return;
            }
            try (JsonReader reader = new JsonReader(new InputStreamReader(zip.getInputStream(items), StandardCharsets.UTF_8))) {
                reader.beginObject();
                while (reader.hasNext()) {
                    switch (reader.nextName()) {
                        case SKULL_SKIN_HASHES -> {
                            reader.beginArray();
                            while (reader.hasNext()) {
                                this.fixed.add(reader.nextString());
                            }
                            reader.endArray();
                        }
                        case ENTRIES -> {
                            if (allowed.isEmpty()) {
                                return;
                            }
                            reader.beginArray();
                            while (reader.hasNext()) {
                                this.readEntry(reader, allowed);
                            }
                            reader.endArray();
                        }
                        default -> reader.skipValue();
                    }
                }
                reader.endObject();
            }
        }
    }

    private void readEntry(JsonReader reader, Set<String> allowed) throws IOException {
        String type = null;
        String model = null;
        JsonArray variants = null;
        reader.beginObject();
        while (reader.hasNext()) {
            String field = reader.nextName();
            if (ITEM_TYPE.equals(field)) {
                type = reader.nextString();
            } else if (MODEL.equals(field)) {
                model = reader.nextString();
            } else if (VARIANTS.equals(field) && (type == null || PLAYER_HEAD.equals(type))) {
                variants = JsonParser.parseReader(reader).getAsJsonArray();
            } else {
                reader.skipValue();
            }
        }
        reader.endObject();
        if (!PLAYER_HEAD.equals(type) || variants == null) {
            return;
        }
        List<Branch> branches = new ArrayList<>();
        boolean dynamic = false;
        for (JsonElement element : variants) {
            JsonObject variant = element.getAsJsonObject();
            if (variant.has(WORLD_VIEW)) {
                continue;
            }
            String id = variant.has(HEAD_MODEL) ? variant.get(HEAD_MODEL).getAsString() : null;
            String enabled = id != null && allowed.contains(id) ? id : null;
            dynamic |= enabled != null;
            // 按 Geyser 的优先级保留固定分支，防止落入后面的动态默认分支。
            branches.add(readBranch(enabled, variant.getAsJsonArray(CONDITIONS)));
        }
        if (dynamic) {
            this.models.put(model, branches);
        }
    }

    private static Branch readBranch(@Nullable String model, @Nullable JsonArray values) {
        if (values == null) {
            return new Branch(model, List.of(), false);
        }
        boolean hasOtherConditions = false;
        List<Predicate<JsonObject>> predicates = new ArrayList<>(values.size());
        for (JsonElement element : values) {
            JsonObject condition = element.getAsJsonObject();
            String property = condition.get(PROPERTY).getAsString();
            if (!"custom_model_data".equals(property) && !"minecraft:custom_model_data".equals(property)) {
                hasOtherConditions = true;
                continue;
            }
            int index = condition.has("index") ? condition.get("index").getAsInt() : 0;
            if (condition.has(EXPECTED)) {
                boolean expected = condition.get(EXPECTED).getAsBoolean();
                predicates.add(data -> {
                    JsonElement flag = component(data, "flags", index);
                    return (flag != null && flag.getAsBoolean()) == expected;
                });
            } else if (condition.has(VALUES)) {
                JsonArray strings = condition.getAsJsonArray(VALUES);
                boolean negated = condition.has(NEGATED) && condition.get(NEGATED).getAsBoolean();
                predicates.add(data -> strings.contains(component(data, "strings", index)) != negated);
            } else {
                float scale = condition.has(SCALE) ? condition.get(SCALE).getAsFloat() : 1;
                float min = condition.has(MIN_INCLUSIVE) ? condition.get(MIN_INCLUSIVE).getAsFloat() : Float.NEGATIVE_INFINITY;
                float max = condition.has(MAX_EXCLUSIVE) ? condition.get(MAX_EXCLUSIVE).getAsFloat() : Float.POSITIVE_INFINITY;
                predicates.add(data -> {
                    JsonElement number = component(data, "floats", index);
                    float value = number == null ? 0 : number.getAsFloat() * scale;
                    return value >= min && value < max;
                });
            }
        }
        return new Branch(model, predicates, hasOtherConditions);
    }

    @Nullable
    private static JsonElement component(@Nullable JsonObject data, String key, int index) {
        JsonArray values = data == null ? null : data.getAsJsonArray(key);
        return values == null || index >= values.size() ? null : values.get(index);
    }

    private record Branch(@Nullable String model, List<Predicate<JsonObject>> conditions, boolean hasOtherConditions) {
        boolean matches(@Nullable JsonObject data) {
            for (Predicate<JsonObject> condition : this.conditions) {
                if (!condition.test(data)) {
                    return false;
                }
            }
            return true;
        }
    }
}
