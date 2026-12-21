package net.momirealms.craftengine.bedrock.geyser.pack;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.momirealms.craftengine.bedrock.PlayerHeadList;
import net.momirealms.craftengine.bedrock.RegistrationPlanKind;
import net.momirealms.craftengine.bedrock.geyser.locale.GeyserTranslationManager;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static net.momirealms.craftengine.bedrock.BedrockPackLayout.*;

public final class GeyserRegistrationPlan {
    private static final Pattern VERSION_PATTERN = Pattern.compile("([1-9][0-9]*)\\.(0|[1-9][0-9]?)(?:\\.(0|[1-9][0-9]?))?");
    private final RegistrationPlanKind kind;
    private final byte[] utf8;
    private final int sourceVersion;
    private final Map<String, int[]> stateMappings = new LinkedHashMap<>();
    private final Set<String> skullSkinHashes = new LinkedHashSet<>();
    private final GeyserHeadModels headModels = new GeyserHeadModels();
    private PlayerHeadList playerHeads = PlayerHeadList.EMPTY;

    GeyserRegistrationPlan(RegistrationPlanKind kind, byte[] utf8) throws IOException {
        this.kind = kind;
        this.utf8 = utf8;
        try {
            this.sourceVersion = this.visit(null);
        } catch (FormatException exception) {
            throw exception;
        } catch (IOException | RuntimeException exception) {
            throw new IOException("Invalid registration plan " + kind.file(), exception);
        }
    }

    public int sourceVersion() {
        return this.sourceVersion;
    }

    public Map<String, int[]> stateMappings() {
        return this.stateMappings;
    }

    public Set<String> skullSkinHashes() {
        return this.skullSkinHashes;
    }

    void loadPlayerHeads(Path path) throws IOException {
        this.playerHeads = PlayerHeadList.read(path);
        this.skullSkinHashes.addAll(this.playerHeads.ordinary());
    }

    public GeyserHeadModels headModels() {
        return this.headModels;
    }

    public PlayerHeadList playerHeads() {
        return this.playerHeads;
    }

    public void forEachEntry(BiConsumer<JsonElement, Boolean> consumer) {
        try {
            this.visit(consumer);
        } catch (IOException exception) {
            throw new UncheckedIOException("Failed to read " + this.kind.file(), exception);
        }
    }

    // 事件总线无法撤回已经注册的对象。先检查整份计划的结构，事件到达时才逐条构造 JSON 对象。
    private int visit(@Nullable BiConsumer<JsonElement, Boolean> consumer) throws IOException {
        try (JsonReader reader = new JsonReader(new InputStreamReader(new ByteArrayInputStream(this.utf8), StandardCharsets.UTF_8))) {
            reader.setStrictness(Strictness.STRICT);
            reader.beginObject();
            if (!reader.hasNext() || !KIND.equals(reader.nextName()) || !this.kind.id().equals(reader.nextString()) || !reader.hasNext() || !FORMAT_VERSION.equals(reader.nextName()) || reader.peek() != JsonToken.NUMBER) {
                throw new FormatException(GeyserTranslationManager.message("registration.invalid_format", this.kind.file()));
            }
            int currentVersion = reader.nextInt();
            int targetVersion = this.kind.formatVersion();
            if (currentVersion != targetVersion) {
                throw new FormatException(GeyserTranslationManager.message("registration.version_mismatch", this.kind.file(), currentVersion, targetVersion));
            }
            int version = 0;
            if (this.kind == RegistrationPlanKind.ITEM) {
                if (!SOURCE_VERSION.equals(reader.nextName()) || reader.peek() != JsonToken.STRING) {
                    throw new IOException("Missing item source version");
                }
                if (consumer == null) {
                    version = sourceVersion(reader.nextString());
                } else {
                    reader.skipValue();
                }
            }
            String field = reader.nextName();
            if (this.kind == RegistrationPlanKind.ITEM && SKULL_SKIN_HASHES.equals(field)) {
                if (consumer == null) {
                    reader.beginArray();
                    while (reader.hasNext()) {
                        this.skullSkinHashes.add(reader.nextString());
                    }
                    reader.endArray();
                } else {
                    reader.skipValue();
                }
                field = reader.nextName();
            } else if (this.kind == RegistrationPlanKind.BLOCK && WORLD_STATE_MAPPINGS.equals(field)) {
                if (consumer == null) {
                    this.readMappings(reader);
                } else {
                    reader.skipValue();
                }
                field = reader.nextName();
            }
            if (!ENTRIES.equals(field)) {
                throw new IOException("Expected registration entries");
            }
            this.readEntries(reader, consumer, false);
            if (this.kind == RegistrationPlanKind.BLOCK && reader.hasNext()) {
                if (!VANILLA_OVERRIDES.equals(reader.nextName())) {
                    throw new IOException("Expected vanilla overrides");
                }
                this.readEntries(reader, consumer, true);
            }
            reader.endObject();
            if (reader.peek() != JsonToken.END_DOCUMENT) {
                throw new IOException("Unexpected trailing registration data");
            }
            return version;
        }
    }

    private static int sourceVersion(String value) throws IOException {
        Matcher parts = VERSION_PATTERN.matcher(value);
        if (!parts.matches()) {
            throw new IOException("Invalid item source version " + value);
        }
        int patch = parts.start(3) < 0 ? 0 : Integer.parseInt(parts.group(3));
        int major = Math.multiplyExact(Integer.parseInt(parts.group(1)), 10000);
        int version = Math.addExact(major, Integer.parseInt(parts.group(2)) * 100 + patch);
        if (version < 12104) {
            throw new IOException("Unsupported item source version " + value);
        }
        return version;
    }

    private void readMappings(JsonReader reader) throws IOException {
        reader.beginObject();
        IntArrayList ids = new IntArrayList();
        while (reader.hasNext()) {
            String state = reader.nextName();
            reader.beginArray();
            ids.clear();
            while (reader.hasNext()) {
                int id = reader.nextInt();
                if (id < 0) {
                    throw new IOException("Negative server state ID " + id + " for " + state);
                }
                ids.add(id);
            }
            reader.endArray();
            this.stateMappings.put(state, ids.toIntArray());
        }
        reader.endObject();
    }

    private void readEntries(JsonReader reader, @Nullable BiConsumer<JsonElement, Boolean> consumer, boolean override) throws IOException {
        reader.beginArray();
        while (reader.hasNext()) {
            if (consumer != null) {
                consumer.accept(JsonParser.parseReader(reader), override);
            } else if (this.kind == RegistrationPlanKind.ITEM) {
                this.readHeadModels(reader);
            } else {
                reader.skipValue();
            }
        }
        reader.endArray();
    }

    // 方块注册早于物品注册，首次校验时只读取玩家头颅的展示分支。
    private void readHeadModels(JsonReader reader) throws IOException {
        reader.beginObject();
        boolean head = false;
        while (reader.hasNext()) {
            String name = reader.nextName();
            if (ITEM_TYPE.equals(name)) {
                head = "minecraft:player_head".equals(reader.nextString());
            } else if (head && VARIANTS.equals(name)) {
                reader.beginArray();
                while (reader.hasNext()) {
                    this.headModels.add(JsonParser.parseReader(reader).getAsJsonObject());
                }
                reader.endArray();
            } else {
                reader.skipValue();
            }
        }
        reader.endObject();
    }

    static final class FormatException extends IOException {
        private FormatException(String message) {
            super(message);
        }
    }
}
