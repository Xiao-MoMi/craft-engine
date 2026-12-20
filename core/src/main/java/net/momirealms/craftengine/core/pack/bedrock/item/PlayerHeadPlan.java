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
import net.momirealms.craftengine.core.util.Key;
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
    private static final Key PLAYER_HEAD_KEY = Key.minecraft("player_head");
    private static final String PLAYER_HEAD = PLAYER_HEAD_KEY.asString();
    static final PlayerHeadPlan EMPTY = new PlayerHeadPlan();
    static final String ORDINARY = "";
    private final String mappedHead = ItemModelMappings.getMappings().getOrDefault(PLAYER_HEAD_KEY, PLAYER_HEAD_KEY).asString();
    private final Set<String> fixedAnywhere = new HashSet<>();
    private Set<String> fixed = this.fixedAnywhere;
    private final Set<String> headModelIds = new HashSet<>();
    private final Map<String, List<Definition>> models = new HashMap<>();

    private PlayerHeadPlan() {
    }

    Set<String> fixed() {
        return this.fixed;
    }

    Set<String> fixedAnywhere() {
        return this.fixedAnywhere;
    }

    Set<String> headModelIds() {
        return this.headModelIds;
    }

    @Nullable
    String model(Item item) {
        Object model = item.getExactComponent(DataComponentKeys.ITEM_MODEL);
        String key = model == null ? PLAYER_HEAD : model.toString();
        boolean vanilla = this.isVanilla(key);
        List<Definition> definitions = this.models.get(key);
        if (definitions == null) {
            return vanilla ? ORDINARY : null;
        }
        String candidate = null;
        JsonObject data = null;
        boolean readData = false;
        // 分支优先级只在同一物品定义内有效。共用 item_model 的其他物品和输出目录也要独立匹配。
        for (int i = 0; i < definitions.size(); i++) {
            for (Branch branch : definitions.get(i).branches) {
                if (!readData && !branch.conditions.isEmpty()) {
                    data = item.getComponentAsJson(DataComponentKeys.CUSTOM_MODEL_DATA) instanceof JsonObject object ? object : null;
                    readData = true;
                }
                if (!branch.matches(data)) {
                    continue;
                }
                if (branch.model == null || (candidate != null && !candidate.equals(branch.model))) {
                    return null;
                }
                candidate = branch.model;
                if (!branch.hasOtherConditions) {
                    break;
                }
            }
        }
        // 空串不是合法的 CE ID，可随模型 ID 一起合并异步查询。null 仅记皮肤，不登记普通用途。
        return candidate == null && vanilla ? ORDINARY : candidate;
    }

    private boolean isVanilla(String key) {
        return PLAYER_HEAD.equals(key) || this.mappedHead.equals(key);
    }

    static PlayerHeadPlan merge(Collection<PlayerHeadPlan> plans) {
        if (plans.isEmpty()) {
            return EMPTY;
        }
        PlayerHeadPlan merged = new PlayerHeadPlan();
        // 全部目录都固定的皮肤免于计数，只要有一个目录固定就要保留身份和模型。
        merged.fixed = new HashSet<>(plans.iterator().next().fixed);
        for (PlayerHeadPlan plan : plans) {
            merged.fixed.retainAll(plan.fixed);
            merged.fixedAnywhere.addAll(plan.fixed);
            merged.headModelIds.addAll(plan.headModelIds);
            plan.models.forEach((key, definitions) -> merged.models.computeIfAbsent(key, ignored -> new ArrayList<>()).addAll(definitions));
        }
        if (!merged.models.isEmpty()) {
            ItemModelMappings.getMappings().forEach((original, mapped) -> {
                List<Definition> definitions = merged.models.get(mapped.asString());
                if (definitions != null && !original.equals(mapped)) {
                    merged.models.computeIfAbsent(original.asString(), ignored -> new ArrayList<>(definitions.size())).addAll(definitions);
                }
            });
            merged.models.entrySet().removeIf(entry -> !merged.isVanilla(entry.getKey()) && entry.getValue().stream().noneMatch(Definition::dynamic));
        }
        return merged;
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
        return plan;
    }

    private void readBundle(Path bundle, Set<String> allowed) throws IOException {
        try (ZipFile zip = new ZipFile(bundle.toFile())) {
            ZipEntry items = zip.getEntry(RegistrationPlanKind.ITEM.file());
            if (items == null) {
                throw new IOException("Missing " + RegistrationPlanKind.ITEM.file() + " in " + bundle);
            }
            try (JsonReader reader = new JsonReader(new InputStreamReader(zip.getInputStream(items), StandardCharsets.UTF_8))) {
                reader.beginObject();
                boolean hasEntries = false;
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
                            hasEntries = true;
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
                if (!hasEntries) {
                    throw new IOException("Missing item entries in " + bundle);
                }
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
            if (id != null) {
                this.headModelIds.add(id);
            }
            String enabled = id != null && allowed.contains(id) ? id : null;
            dynamic |= enabled != null;
            // 按 Geyser 的优先级保留固定分支，防止落入后面的动态默认分支。
            branches.add(readBranch(enabled, variant.getAsJsonArray(CONDITIONS)));
        }
        if (!branches.isEmpty()) {
            this.models.computeIfAbsent(model, ignored -> new ArrayList<>(1)).add(new Definition(branches.toArray(Branch[]::new), dynamic));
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

    private record Definition(Branch[] branches, boolean dynamic) {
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
