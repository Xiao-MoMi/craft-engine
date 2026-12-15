package net.momirealms.craftengine.bedrock.geyser.block;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import it.unimi.dsi.fastutil.ints.*;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntMaps;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import org.geysermc.geyser.GeyserBootstrap;
import org.geysermc.geyser.GeyserImpl;
import org.geysermc.geyser.api.util.PlatformType;
import org.geysermc.geyser.level.physics.BoundingBox;
import org.geysermc.geyser.registry.BlockRegistries;
import org.geysermc.geyser.translator.collision.BlockCollision;
import org.geysermc.geyser.translator.collision.OtherCollision;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.IntUnaryOperator;

public final class GeyserWorldBlocks {
    private static final boolean[] NO_CUSTOM_VISUAL_STATES = new boolean[0];
    private final List<Definition> pendingDefinitions = new ArrayList<>();
    private Map<String, int[]> pendingStateMappings = Map.of();
    private final Object2IntMap<String> registeredAliases = new Object2IntOpenHashMap<>();
    private final Int2ObjectMap<CollisionOverride> collisions = new Int2ObjectOpenHashMap<>();
    private volatile boolean[] customVisualStates = NO_CUSTOM_VISUAL_STATES;
    private GeyserSpigotWorldManagerHook worldManagerHook;

    void clearPending() {
        this.pendingDefinitions.clear();
        this.pendingStateMappings = Map.of();
    }

    void add(Definition definition) {
        this.pendingDefinitions.add(definition);
    }

    void stateMappings(Map<String, int[]> mappings) {
        this.pendingStateMappings = mappings;
    }

    record Definition(String state, ServerState[] servers, @Nullable BlockCollision collision) {

        static Definition read(JsonObject display) {
            JsonArray states = display.getAsJsonArray("server_states");
            ServerState[] servers = new ServerState[states.size()];
            for (int i = 0; i < servers.length; i++) {
                JsonObject server = states.get(i).getAsJsonObject();
                int id = Integer.parseInt(server.get("id").getAsString());
                if (id < 0) {
                    throw new IllegalArgumentException("Negative server state ID " + id + " for " + server.get("state").getAsString());
                }
                servers[i] = new ServerState(id, server.get("state").getAsString());
            }
            BlockCollision collision = display.has("collision_boxes") ? GeyserWorldBlocks.collision(display.getAsJsonArray("collision_boxes")) : null;
            return new Definition(display.get("java_state").getAsString(), servers, collision);
        }
    }

    private record ServerState(int id, String alias) {
    }

    public boolean contains(int visualState) {
        boolean[] states = this.customVisualStates;
        return visualState >= 0 && visualState < states.length && states[visualState];
    }

    public boolean isEmpty() {
        return this.customVisualStates.length == 0;
    }

    public void install() {
        if (this.pendingDefinitions.isEmpty() && this.pendingStateMappings.isEmpty()) {
            return;
        }
        Map<String, Integer> identifiers = BlockRegistries.JAVA_BLOCK_STATE_IDENTIFIER_TO_ID.get();
        Int2IntMap serverToVisualStates = new Int2IntOpenHashMap();
        this.loadStateMappings(identifiers, serverToVisualStates);
        this.registerDefinitions(identifiers, serverToVisualStates);
        this.installWorldManager(serverToVisualStates);
    }

    private void loadStateMappings(Map<String, Integer> identifiers, Int2IntMap serverToVisualStates) {
        // Native world queries return server IDs even for blocks that keep their vanilla visuals.
        for (Map.Entry<String, int[]> entry : this.pendingStateMappings.entrySet()) {
            Integer visualState = identifiers.get(entry.getKey());
            if (visualState != null) {
                for (int id : entry.getValue()) {
                    serverToVisualStates.put(id, visualState.intValue());
                }
            }
        }
        this.pendingStateMappings = Map.of();
    }

    private void registerDefinitions(Map<String, Integer> identifiers, Int2IntMap serverToVisualStates) {
        if (this.pendingDefinitions.isEmpty()) {
            return;
        }
        boolean[] customStates = this.customVisualStates;
        if (customStates.length == 0) {
            customStates = new boolean[BlockRegistries.BLOCK_STATES.get().size()];
        }
        for (Definition definition : this.pendingDefinitions) {
            String state = definition.state();
            Integer visualStateId = identifiers.get(state);
            if (visualStateId == null) {
                throw new IllegalStateException("Unknown visual block state: " + state);
            }
            int visualState = visualStateId;
            customStates[visualState] = true;
            if (definition.collision() != null) {
                List<BlockCollision> collisions = BlockRegistries.COLLISIONS.get();
                BlockCollision installed = definition.collision();
                BlockCollision original = collisions.set(visualState, installed);
                CollisionOverride previous = this.collisions.get(visualState);
                this.collisions.put(visualState, new CollisionOverride(previous != null && previous.installed() == original ? previous.original() : original, installed));
            }
            for (ServerState server : definition.servers()) {
                serverToVisualStates.put(server.id(), visualState);
                String alias = server.alias();
                if (!identifiers.containsKey(alias)) {
                    identifiers.put(alias, visualStateId);
                    this.registeredAliases.put(alias, visualState);
                }
            }
        }
        this.customVisualStates = customStates;
        this.pendingDefinitions.clear();
    }

    private void installWorldManager(Int2IntMap serverToVisualStates) {
        if (serverToVisualStates.isEmpty()) {
            return;
        }
        GeyserImpl geyser = GeyserImpl.getInstance();
        GeyserBootstrap bootstrap = geyser.getBootstrap();
        if (bootstrap.platformType() == PlatformType.SPIGOT) {
            IntUnaryOperator visualState = stateLookup(serverToVisualStates, BlockRegistries.BLOCK_STATES.get().size());
            this.worldManagerHook = GeyserSpigotWorldManagerHook.install(bootstrap, visualState);
        }
    }

    private static IntUnaryOperator stateLookup(Int2IntMap serverToVisualStates, int knownStateCount) {
        int maxId = 0;
        for (IntIterator ids = serverToVisualStates.keySet().iterator(); ids.hasNext();) {
            maxId = Math.max(maxId, ids.nextInt());
        }
        // 服务端状态 ID 可能稀疏，超出已知状态与映射总数时直接沿用原表。
        if (maxId == Integer.MAX_VALUE || maxId >= (long) knownStateCount + serverToVisualStates.size()) {
            return id -> serverToVisualStates.getOrDefault(id, id);
        }
        int[] visualStates = new int[maxId + 1];
        for (int id = 0; id < visualStates.length; id++) {
            visualStates[id] = id;
        }
        for (Int2IntMap.Entry entry : Int2IntMaps.fastIterable(serverToVisualStates)) {
            visualStates[entry.getIntKey()] = entry.getIntValue();
        }
        return id -> id >= 0 && id < visualStates.length ? visualStates[id] : id;
    }

    public void uninstall() {
        this.clearPending();
        if (this.worldManagerHook != null) {
            this.worldManagerHook.uninstall();
            this.worldManagerHook = null;
        }

        if (!this.registeredAliases.isEmpty()) {
            Map<String, Integer> identifiers = BlockRegistries.JAVA_BLOCK_STATE_IDENTIFIER_TO_ID.get();
            for (Object2IntMap.Entry<String> entry : Object2IntMaps.fastIterable(this.registeredAliases)) {
                identifiers.remove(entry.getKey(), entry.getIntValue());
            }
        }
        if (!this.collisions.isEmpty()) {
            List<BlockCollision> collisions = BlockRegistries.COLLISIONS.get();
            for (Int2ObjectMap.Entry<CollisionOverride> entry : Int2ObjectMaps.fastIterable(this.collisions)) {
                int index = entry.getIntKey();
                CollisionOverride override = entry.getValue();
                if (collisions.get(index) == override.installed()) {
                    collisions.set(index, override.original());
                }
            }
            this.collisions.clear();
        }
        this.customVisualStates = NO_CUSTOM_VISUAL_STATES;
        this.registeredAliases.clear();
    }

    private record CollisionOverride(BlockCollision original, BlockCollision installed) {
    }

    private static BlockCollision collision(JsonArray boxes) {
        BoundingBox[] bounds = new BoundingBox[boxes.size()];
        for (int i = 0; i < boxes.size(); i++) {
            JsonObject box = boxes.get(i).getAsJsonObject();
            JsonArray origin = box.getAsJsonArray("origin");
            JsonArray size = box.getAsJsonArray("size");
            double x = size.get(0).getAsDouble() / 16;
            double y = size.get(1).getAsDouble() / 16;
            double z = size.get(2).getAsDouble() / 16;
            // Component X is mirrored; Geyser's movement checks use Java world coordinates.
            double centerX = (8 - origin.get(0).getAsDouble()) / 16 - x / 2;
            double centerY = origin.get(1).getAsDouble() / 16 + y / 2;
            double centerZ = (origin.get(2).getAsDouble() + 8) / 16 + z / 2;
            bounds[i] = new BoundingBox(centerX, centerY, centerZ, x, y, z);
        }
        return new OtherCollision(bounds);
    }
}
