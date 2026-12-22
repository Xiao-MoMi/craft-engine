package net.momirealms.craftengine.bedrock.geyser.entity.display.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import it.unimi.dsi.fastutil.ints.IntArrays;
import net.momirealms.craftengine.bedrock.BedrockPackLayout;
import net.momirealms.craftengine.bedrock.BlockStateKey;
import net.momirealms.craftengine.bedrock.geyser.entity.display.DisplayEntityDefinitions;
import net.momirealms.craftengine.bedrock.geyser.locale.GeyserTranslationManager;
import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayer;
import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayerManager;
import net.momirealms.craftengine.bedrock.network.NativeModelPayload;
import org.cloudburstmc.math.vector.Vector2f;
import org.cloudburstmc.math.vector.Vector3f;
import org.geysermc.geyser.api.entity.custom.CustomEntityDefinition;
import org.geysermc.geyser.api.event.lifecycle.GeyserDefineEntitiesEvent;
import org.geysermc.geyser.api.event.lifecycle.GeyserDefineEntityPropertiesEvent;
import org.geysermc.geyser.api.util.Identifier;
import org.geysermc.geyser.entity.BedrockEntityDefinition;
import org.geysermc.geyser.entity.EntityTypeBase;
import org.geysermc.geyser.entity.VanillaEntityType;
import org.geysermc.geyser.entity.factory.EntityFactory;
import org.geysermc.geyser.level.block.type.BlockState;
import org.geysermc.geyser.registry.Registries;
import org.geysermc.geyser.registry.type.ItemMapping;
import org.geysermc.geyser.session.GeyserSession;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.MetadataTypes;
import org.geysermc.mcprotocollib.protocol.data.game.entity.type.EntityType;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@SuppressWarnings("UnstableApiUsage")
public final class GeyserModelDisplayManager {
    static final int DEFAULT_DISPLAY_CONTEXT = 0;

    private final GeyserPlayerManager players;
    private Models models = new Models();
    private List<ModelDisplayProperties> carriers = List.of();
    private Int2ObjectMap<GeyserHeldItemTypes> heldItemTypes = Int2ObjectMaps.emptyMap();
    private Model heldBlock;
    private VanillaEntityType<GeyserModelDisplayEntity> itemDefinition;
    private VanillaEntityType<GeyserModelDisplayEntity> blockDefinition;

    public GeyserModelDisplayManager(GeyserPlayerManager players) {
        this.players = players;
    }

    public GeyserDisplayModelOwners createOwners(GeyserSession session) {
        return this.models.entityItems.isEmpty() ? null : new GeyserDisplayModelOwners(session);
    }

    private static Appearance[] readAppearances(JsonObject displays, @Nullable JsonArray headShapes) {
        Int2IntOpenHashMap headIndices = new Int2IntOpenHashMap(headShapes == null ? 0 : headShapes.size());
        if (headShapes != null) {
            for (int i = 0; i < headShapes.size(); i++) {
                headIndices.put(headShapes.get(i).getAsInt(), i + 1);
            }
        }
        JsonArray values = displays.getAsJsonArray("appearances");
        JsonObject colors = displays.getAsJsonObject("custom_model_data_colors");
        Appearance[] appearances = new Appearance[values.size()];
        appearances[0] = Appearance.EMPTY;
        for (int i = 1; i < appearances.length; i++) {
            JsonArray pose = values.get(i).getAsJsonArray();
            int shape = pose.get(0).getAsInt();
            JsonElement color = colors == null ? null : colors.get(Integer.toString(shape));
            appearances[i] = new Appearance(
                    shape,
                    headIndices.get(shape),
                    readVector(pose, 1, Vector3f.ZERO),
                    readVector(pose, 2, Vector3f.ZERO),
                    readVector(pose, 3, Vector3f.ONE),
                    color == null ? -1 : color.getAsInt()
            );
        }
        return appearances;
    }

    private static Appearance[] readContextAppearances(String identifier, JsonArray indices, Appearance[] appearances) {
        Appearance[] contexts = new Appearance[indices.size()];
        for (int i = 0; i < contexts.length; i++) {
            contexts[i] = appearance(identifier, indices.get(i), appearances);
        }
        return contexts;
    }

    private static Appearance appearance(String identifier, JsonElement index, Appearance[] appearances) {
        int id = Integer.parseInt(index.getAsString());
        if (id < 0 || id >= appearances.length) {
            throw new IllegalArgumentException("Invalid appearance " + id + " for " + identifier);
        }
        return appearances[id];
    }

    private static Vector3f readVector(JsonArray pose, int index, Vector3f fallback) {
        if (pose.size() <= index) {
            return fallback;
        }
        JsonArray xyz = pose.get(index).getAsJsonArray();
        return Vector3f.from(xyz.get(0).getAsFloat(), xyz.get(1).getAsFloat(), xyz.get(2).getAsFloat());
    }

    public void registerEntities(@Nullable JsonObject displays, GeyserDefineEntitiesEvent event) {
        this.disable();
        if (displays == null) {
            return;
        }
        try {
            this.define(displays, event);
        } catch (RuntimeException exception) {
            GeyserTranslationManager.error("display.registration_failed", exception);
        }
    }

    public void define(JsonObject displays, GeyserDefineEntitiesEvent event) {
        JsonArray headShapes = displays.getAsJsonArray("head_shapes");
        Appearance[] appearances = readAppearances(displays, headShapes);
        ModelDisplayProperties modelCarrier = new ModelDisplayProperties(Identifier.of(displays.get("identifier").getAsString()));
        ModelDisplayProperties heldCarrier = new ModelDisplayProperties(Identifier.of(displays.get("vanilla_identifier").getAsString()));
        Models prepared = new Models();
        if (headShapes != null && !headShapes.isEmpty()) {
            prepared.headCarrier = new ModelDisplayProperties(Identifier.of(BedrockPackLayout.DISPLAY_HEAD_IDENTIFIER));
        }
        JsonObject vanilla = displays.getAsJsonObject("vanilla");
        if (vanilla != null) {
            for (Map.Entry<String, JsonElement> entry : vanilla.entrySet()) {
                Appearance[] contexts = readContextAppearances(entry.getKey(), entry.getValue().getAsJsonArray(), appearances);
                ModelDisplayProperties carrier = contexts[DEFAULT_DISPLAY_CONTEXT].shape() == 0 ? heldCarrier : modelCarrier;
                prepared.vanillaItems.put(entry.getKey(), new Model(carrier, contexts));
            }
        }
        JsonObject items = displays.getAsJsonObject("items");
        if (items != null) {
            for (Map.Entry<String, JsonElement> entry : items.entrySet()) {
                Appearance[] contexts = readContextAppearances(entry.getKey(), entry.getValue().getAsJsonArray(), appearances);
                prepared.items.putIfAbsent(entry.getKey(), new Model(modelCarrier, contexts));
            }
        }
        JsonObject entityItems = displays.getAsJsonObject("entity_items");
        if (entityItems != null) {
            for (Map.Entry<String, JsonElement> item : entityItems.entrySet()) {
                for (Map.Entry<String, JsonElement> owner : item.getValue().getAsJsonObject().entrySet()) {
                    Appearance[] contexts = readContextAppearances(item.getKey(), owner.getValue().getAsJsonArray(), appearances);
                    prepared.entityItems.computeIfAbsent(owner.getKey(), ignored -> new LinkedHashMap<>())
                            .putIfAbsent(item.getKey(), new Model(modelCarrier, contexts));
                }
            }
        }
        if (displays.has("blocks")) {
            for (Map.Entry<String, JsonElement> entry : displays.getAsJsonObject("blocks").entrySet()) {
                BlockStateKey state = BlockStateKey.parse(entry.getKey());
                Appearance appearance = appearance(entry.getKey(), entry.getValue(), appearances);
                prepared.blocks.putIfAbsent(state, new Model(modelCarrier, new Appearance[]{appearance}));
            }
        }

        Appearance blockAppearance = new Appearance(0, Vector3f.from(8, 8, -8), Vector3f.from(0, 180, 0), Vector3f.ONE);
        JsonArray partitions = displays.getAsJsonArray(BedrockPackLayout.DISPLAY_PARTITIONS);
        List<ModelDisplayProperties> carriers = new ArrayList<>(3 + (partitions == null ? 0 : partitions.size()));
        carriers.add(modelCarrier);
        if (partitions != null) {
            prepared.partitionStarts = new int[partitions.size()];
            int previous = 1;
            for (int i = 0; i < partitions.size(); i++) {
                JsonArray partition = partitions.get(i).getAsJsonArray();
                if (partition.size() != 2) {
                    throw new IllegalArgumentException("Invalid display partition at index " + i);
                }
                int first = Integer.parseInt(partition.get(0).getAsString());
                if (first <= previous) {
                    throw new IllegalArgumentException("Invalid display partition start " + first + " after " + previous);
                }
                prepared.partitionStarts[i] = first;
                previous = first;
                carriers.add(new ModelDisplayProperties(Identifier.of(partition.get(1).getAsString())));
            }
        }
        carriers.add(heldCarrier);
        if (prepared.headCarrier != null) {
            carriers.add(prepared.headCarrier);
        }
        Map<Identifier, CustomEntityDefinition> definitions = new LinkedHashMap<>();
        for (ModelDisplayProperties carrier : carriers) {
            CustomEntityDefinition definition = CustomEntityDefinition.of(carrier.id());
            if (definition.registered() || definitions.put(carrier.id(), definition) != null) {
                throw new IllegalStateException("Duplicate display carrier " + carrier.id());
            }
        }
        for (CustomEntityDefinition definition : definitions.values()) {
            event.register(definition);
        }
        this.models = prepared;
        this.heldBlock = new Model(heldCarrier, new Appearance[]{blockAppearance});
        this.carriers = carriers;
    }

    public BedrockEntityDefinition emptyCarrier() {
        return this.itemDefinition == null ? null : this.itemDefinition.defaultBedrockDefinition();
    }

    public void properties(GeyserDefineEntityPropertiesEvent event) {
        for (ModelDisplayProperties carrier : this.carriers) {
            carrier.register(event);
        }
    }

    public void initialize() {
        if (this.itemDefinition != null || this.carriers.isEmpty()) {
            return;
        }
        if (this.heldBlock != null) {
            this.heldItemTypes = GeyserHeldItemTypes.load();
        }
        ModelDisplayProperties initialCarrier = this.carriers.getFirst();
        BedrockEntityDefinition bedrock = Registries.BEDROCK_ENTITY_DEFINITIONS.get(initialCarrier.id());
        EntityFactory<GeyserModelDisplayEntity> factory = context -> new GeyserModelDisplayEntity(context, this, initialCarrier);
        this.itemDefinition = DisplayEntityDefinitions.create(factory, EntityType.ITEM_DISPLAY, bedrock, displayEntityBuilder()
                .addTranslator(MetadataTypes.ITEM_STACK, (entity, meta) -> entity.item(meta.getValue()))
                .addTranslator(MetadataTypes.BYTE, (entity, meta) -> entity.context(meta.getValue()))
                .build());
        this.blockDefinition = DisplayEntityDefinitions.create(factory, EntityType.BLOCK_DISPLAY, bedrock, displayEntityBuilder()
                .addTranslator(MetadataTypes.BLOCK_STATE, (entity, meta) -> entity.block((int) meta.getValue()))
                .build());
    }

    @Nullable
    public VanillaEntityType<?> itemDefinition() {
        return this.itemDefinition;
    }

    @Nullable
    public VanillaEntityType<?> blockDefinition() {
        return this.blockDefinition;
    }

    private static EntityTypeBase.Builder<GeyserModelDisplayEntity> displayEntityBuilder() {
        EntityTypeBase.Builder<GeyserModelDisplayEntity> base = EntityTypeBase.baseBuilder(GeyserModelDisplayEntity.class);
        for (int i = 0; i < 8; i++) {
            base.addTranslator(null);
        }
        return base.heightAndWidth(0)
                .addTranslator(MetadataTypes.INT, (entity, meta) -> entity.startInterpolation(meta.getValue()))
                .addTranslator(MetadataTypes.INT, (entity, meta) -> entity.duration(meta.getValue()))
                .addTranslator(MetadataTypes.INT, (entity, meta) -> entity.teleportDuration(meta.getValue()))
                .addTranslator(MetadataTypes.VECTOR3, (entity, meta) -> entity.translation(meta.getValue()))
                .addTranslator(MetadataTypes.VECTOR3, (entity, meta) -> entity.scale(meta.getValue()))
                .addTranslator(MetadataTypes.QUATERNION, (entity, meta) -> entity.left(meta.getValue()))
                .addTranslator(MetadataTypes.QUATERNION, (entity, meta) -> entity.right(meta.getValue()))
                .addTranslator(MetadataTypes.BYTE, (entity, meta) -> entity.billboard(meta.getValue()))
                .addTranslator(null)
                .addTranslator(MetadataTypes.FLOAT, (entity, meta) -> entity.viewRange(meta.getValue()))
                .addTranslator(null)
                .addTranslator(null)
                .addTranslator(null)
                .addTranslator(null)
                .addTranslator(null);
    }

    public void disable() {
        this.itemDefinition = null;
        this.blockDefinition = null;
        this.models = new Models();
        this.heldItemTypes = Int2ObjectMaps.emptyMap();
        this.heldBlock = null;
        this.carriers = List.of();
    }

    public void updateOwner(GeyserPlayer player, NativeModelPayload.DisplayBones state) {
        if (player.displayOwners() == null || !this.models.entityItems.containsKey(state.model())) {
            return;
        }
        GeyserSession session = player.session();
        session.ensureInEventLoop(() -> {
            if (!player.isClosed()) {
                player.displayOwners().update(state);
            }
        });
    }

    public void removeOwner(GeyserPlayer player, UUID instance) {
        GeyserSession session = player.session();
        session.ensureInEventLoop(() -> {
            GeyserDisplayModelOwners tracked = player.displayOwners();
            if (tracked != null && !player.isClosed()) {
                tracked.remove(instance);
            }
        });
    }

    @Nullable
    Vector2f cameraAngles(GeyserSession session) {
        GeyserPlayer player = this.players.get(session);
        return player == null ? null : player.displayCameraAngles();
    }

    @Nullable
    GeyserPlayer headViewer(GeyserSession session) {
        return this.models.headCarrier == null ? null : this.players.get(session);
    }

    ModelDisplayProperties headCarrier() {
        return this.models.headCarrier;
    }

    ModelDisplayProperties modelCarrier(Model model, int shape) {
        int[] starts = this.models.partitionStarts;
        if (shape == 0 || starts.length == 0) {
            return model.carrier();
        }
        // 首片不在分片表中，命中起点时进入下一片，其余形状的插入点就是载体下标。
        int index = Arrays.binarySearch(starts, shape);
        return this.carriers.get(index < 0 ? -index - 1 : index + 1);
    }

    Model resolve(String identifier, GeyserSession session, int entityId) {
        if (this.models.entityItems.isEmpty()) {
            return this.models.items.get(identifier);
        }
        GeyserPlayer player = this.players.get(session);
        GeyserDisplayModelOwners tracked = player == null ? null : player.displayOwners();
        if (tracked != null) {
            Map<String, Model> models = this.models.entityItems.get(tracked.model(entityId));
            if (models != null) {
                return models.getOrDefault(identifier, this.models.items.get(identifier));
            }
        }
        return this.models.items.get(identifier);
    }

    @Nullable
    Model block(BlockState state) {
        Models models = this.models;
        if (models.blocks.isEmpty()) {
            return null;
        }
        int id = state.javaId();
        Model model = models.blocksById.get(id);
        if (model == null) {
            // 仅缓存 Java 状态查找结果。未命中时，实体仍须使用当前连接的物品和方块调色板。
            model = models.blocks.getOrDefault(BlockStateKey.parse(state.toString()), Models.MISSING);
            models.blocksById.put(id, model);
        }
        return model == Models.MISSING ? null : model;
    }

    Model heldBlock() {
        return this.heldBlock;
    }

    GeyserHeldItemTypes heldItemTypes(int protocol) {
        return this.heldItemTypes.getOrDefault(protocol, GeyserHeldItemTypes.EMPTY);
    }

    Model vanilla(ItemMapping mapping) {
        return this.models.vanillaItems.get(mapping.getJavaItem().javaIdentifier().toString());
    }

    private static final class Models {
        private static final Model MISSING = new Model(null, new Appearance[0]);
        private final Map<String, Model> items = new LinkedHashMap<>();
        private final Map<String, Map<String, Model>> entityItems = new LinkedHashMap<>();
        private final Map<String, Model> vanillaItems = new LinkedHashMap<>();
        private final Map<BlockStateKey, Model> blocks = new LinkedHashMap<>();
        private final Map<Integer, Model> blocksById = new ConcurrentHashMap<>();
        private int[] partitionStarts = IntArrays.EMPTY_ARRAY;
        private ModelDisplayProperties headCarrier;
    }

    record Appearance(
            int shape,
            int headShape,
            Vector3f translation,
            Vector3f rotation,
            Vector3f scale,
            int tintSource
    ) {
        static final Appearance EMPTY = new Appearance(0, Vector3f.ZERO, Vector3f.ZERO, Vector3f.ONE);

        Appearance(int shape, Vector3f translation, Vector3f rotation, Vector3f scale) {
            this(
                    shape,
                    0,
                    translation,
                    rotation,
                    scale,
                    -1
            );
        }
    }

    record Model(ModelDisplayProperties carrier, Appearance[] appearances) {
        Appearance appearance(int context) {
            return context >= 0 && context < this.appearances.length ? this.appearances[context] : Appearance.EMPTY;
        }
    }
}
