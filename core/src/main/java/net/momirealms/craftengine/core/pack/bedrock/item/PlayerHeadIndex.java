package net.momirealms.craftengine.core.pack.bedrock.item;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.momirealms.sparrow.nbt.CompoundTag;
import net.momirealms.sparrow.nbt.ListTag;
import net.momirealms.sparrow.nbt.StringTag;

import static net.momirealms.craftengine.bedrock.BedrockPackLayout.*;

public final class PlayerHeadIndex {
    static final int VERSION = 1;
    static final String OTHER_CONDITIONS = "other_conditions";
    private final ListTag fixed = new ListTag();
    private final ListTag entries = new ListTag();

    void addFixed(String hash) {
        this.fixed.add(new StringTag(hash));
    }

    void add(String model, JsonArray variants) {
        ListTag branches = new ListTag();
        String headModel = null;
        for (JsonElement element : variants) {
            JsonObject variant = element.getAsJsonObject();
            // 同一变体的世界别名紧跟在一起，排在主分支之前。任一场景可换肤就按主分支的条件采集一次。
            if (variant.has(HEAD_MODEL)) {
                headModel = variant.get(HEAD_MODEL).getAsString();
            } else if (variant.has(HELD_HEAD_MODEL)) {
                headModel = variant.get(HELD_HEAD_MODEL).getAsString();
            } else if (variant.has(DISPLAY_HEAD_MODEL)) {
                headModel = variant.get(DISPLAY_HEAD_MODEL).getAsString();
            }
            if (variant.has(WORLD_VIEW)) {
                continue;
            }
            // 固定分支也参与优先级匹配，不能让它落入后面的动态默认分支。
            CompoundTag branch = new CompoundTag();
            if (headModel != null) {
                branch.putString(HEAD_MODEL, headModel);
                headModel = null;
            }
            if (variant.has(CONDITIONS)) {
                writeConditions(branch, variant.getAsJsonArray(CONDITIONS));
            }
            branches.add(branch);
        }
        if (!branches.isEmpty()) {
            CompoundTag entry = new CompoundTag();
            entry.putString(MODEL, model);
            entry.put(VARIANTS, branches);
            this.entries.add(entry);
        }
    }

    private static void writeConditions(CompoundTag branch, JsonArray conditions) {
        ListTag matches = new ListTag();
        for (JsonElement element : conditions) {
            JsonObject condition = element.getAsJsonObject();
            String property = condition.get(PROPERTY).getAsString();
            if (!"custom_model_data".equals(property) && !"minecraft:custom_model_data".equals(property)) {
                branch.putBoolean(OTHER_CONDITIONS, true);
                continue;
            }
            CompoundTag match = new CompoundTag();
            match.putInt("index", condition.has("index") ? condition.get("index").getAsInt() : 0);
            if (condition.has(EXPECTED)) {
                match.putBoolean(EXPECTED, condition.get(EXPECTED).getAsBoolean());
            } else if (condition.has(VALUES)) {
                ListTag strings = new ListTag();
                for (JsonElement value : condition.getAsJsonArray(VALUES)) {
                    strings.add(new StringTag(value.getAsString()));
                }
                match.put(VALUES, strings);
                match.putBoolean(NEGATED, condition.has(NEGATED) && condition.get(NEGATED).getAsBoolean());
            } else {
                match.putFloat(SCALE, condition.has(SCALE) ? condition.get(SCALE).getAsFloat() : 1);
                match.putFloat(MIN_INCLUSIVE, condition.has(MIN_INCLUSIVE) ? condition.get(MIN_INCLUSIVE).getAsFloat() : Float.NEGATIVE_INFINITY);
                match.putFloat(MAX_EXCLUSIVE, condition.has(MAX_EXCLUSIVE) ? condition.get(MAX_EXCLUSIVE).getAsFloat() : Float.POSITIVE_INFINITY);
            }
            matches.add(match);
        }
        if (!matches.isEmpty()) {
            branch.put(CONDITIONS, matches);
        }
    }

    CompoundTag data() {
        CompoundTag data = new CompoundTag();
        data.putInt(FORMAT_VERSION, VERSION);
        data.put(SKULL_SKIN_HASHES, this.fixed);
        data.put(ENTRIES, this.entries);
        return data;
    }
}
