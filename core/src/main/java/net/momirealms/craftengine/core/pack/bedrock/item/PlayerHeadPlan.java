package net.momirealms.craftengine.core.pack.bedrock.item;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.component.DataComponentKeys;
import net.momirealms.craftengine.core.item.network.ItemModelMappings;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.sparrow.nbt.CompoundTag;
import net.momirealms.sparrow.nbt.ListTag;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.*;
import java.util.function.Predicate;

import static net.momirealms.craftengine.bedrock.BedrockPackLayout.*;

final class PlayerHeadPlan {
    private static final Key PLAYER_HEAD_KEY = Key.minecraft("player_head");
    private static final String PLAYER_HEAD = PLAYER_HEAD_KEY.asString();
    static final PlayerHeadPlan MISSING = new PlayerHeadPlan();
    static final String ORDINARY = "";
    private final String mappedHead = ItemModelMappings.activeMappings().getOrDefault(PLAYER_HEAD_KEY, PLAYER_HEAD_KEY).asString();
    private final Set<String> fixed = new HashSet<>();
    private final Set<String> headModelIds = new HashSet<>();
    private final Map<String, List<Definition>> models = new HashMap<>();

    private PlayerHeadPlan() {
    }

    Set<String> fixed() {
        return this.fixed;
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
        // 分支优先级只在同一物品定义内有效。共用 item_model 的其他物品也要独立匹配。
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

    static PlayerHeadPlan read(CompoundTag data, Set<String> allowed) throws IOException {
        ListTag hashes = data.getList(SKULL_SKIN_HASHES);
        ListTag entries = data.getList(ENTRIES);
        if (data.getInt(FORMAT_VERSION, 0) != PlayerHeadIndex.VERSION || hashes == null || entries == null) {
            throw new IOException("Invalid Bedrock player head index");
        }
        PlayerHeadPlan plan = new PlayerHeadPlan();
        for (int i = 0; i < hashes.size(); i++) {
            plan.fixed.add(hashes.getString(i));
        }
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.getCompound(i);
            plan.add(entry.getString(MODEL), entry.getList(VARIANTS), allowed);
        }
        if (!plan.models.isEmpty()) {
            ItemModelMappings.activeMappings().forEach((original, mapped) -> {
                List<Definition> definitions = plan.models.get(mapped.asString());
                if (definitions != null && !original.equals(mapped)) {
                    plan.models.computeIfAbsent(original.asString(), ignored -> new ArrayList<>(definitions.size())).addAll(definitions);
                }
            });
            plan.models.entrySet().removeIf(entry -> !plan.isVanilla(entry.getKey()) && entry.getValue().stream().noneMatch(Definition::dynamic));
        }
        return plan;
    }

    private void add(String model, ListTag variants, Set<String> allowed) {
        Branch[] branches = new Branch[variants.size()];
        boolean dynamic = false;
        for (int i = 0; i < branches.length; i++) {
            CompoundTag variant = variants.getCompound(i);
            String id = variant.getString(HEAD_MODEL);
            String enabled = id != null && allowed.contains(id) ? id : null;
            if (enabled != null) {
                this.headModelIds.add(enabled);
                dynamic = true;
            }
            branches[i] = new Branch(enabled, conditions(variant.getList(CONDITIONS)), variant.getBoolean(PlayerHeadIndex.OTHER_CONDITIONS, false));
        }
        this.models.computeIfAbsent(model, ignored -> new ArrayList<>(1)).add(new Definition(branches, dynamic));
    }

    private static List<Predicate<JsonObject>> conditions(@Nullable ListTag values) {
        if (values == null) {
            return List.of();
        }
        List<Predicate<JsonObject>> predicates = new ArrayList<>(values.size());
        for (int i = 0; i < values.size(); i++) {
            CompoundTag condition = values.getCompound(i);
            int index = condition.getInt("index");
            if (condition.containsKey(EXPECTED)) {
                boolean expected = condition.getBoolean(EXPECTED);
                predicates.add(data -> {
                    JsonElement flag = component(data, "flags", index);
                    return (flag != null && flag.getAsBoolean()) == expected;
                });
            } else if (condition.containsKey(VALUES)) {
                ListTag options = condition.getList(VALUES);
                JsonArray strings = new JsonArray(options.size());
                for (int j = 0; j < options.size(); j++) {
                    strings.add(options.getString(j));
                }
                boolean negated = condition.getBoolean(NEGATED);
                predicates.add(data -> strings.contains(component(data, "strings", index)) != negated);
            } else {
                float scale = condition.getFloat(SCALE);
                float min = condition.getFloat(MIN_INCLUSIVE);
                float max = condition.getFloat(MAX_EXCLUSIVE);
                predicates.add(data -> {
                    JsonElement number = component(data, "floats", index);
                    float value = number == null ? 0 : number.getAsFloat() * scale;
                    return value >= min && value < max;
                });
            }
        }
        return predicates;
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
