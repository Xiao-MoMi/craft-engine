package net.momirealms.craftengine.bukkit.util;

import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.block.CapturedBlockStateProxy;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.block.CraftBlockStateProxy;
import net.momirealms.craftengine.proxy.minecraft.core.Vec3iProxy;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerLevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.SaplingBlockProxy;
import net.momirealms.craftengine.proxy.paper.threadedregions.RegionizedWorldDataProxy;
import org.bukkit.Location;
import org.bukkit.TreeType;
import org.bukkit.event.world.StructureGrowEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

public final class TreeGrowthUtils {
    private static final TreeType[] TREE_TYPES = TreeType.values();

    private TreeGrowthUtils() {
    }

    public static TreeType treeType(@Nullable Key feature) {
        if (feature == null || !feature.isMinecraftNamespace()) {
            return TreeType.TREE;
        }
        return switch (feature.value()) {
            case "fancy_oak", "fancy_oak_bees", "fancy_oak_bees_0002", "fancy_oak_bees_002", "fancy_oak_bees_005", "fancy_oak_bees_0002_leaf_litter", "fancy_oak_leaf_litter" -> TreeType.BIG_TREE;
            case "spruce" -> TreeType.REDWOOD;
            case "pine" -> TreeType.TALL_REDWOOD;
            case "mega_spruce" -> TreeType.MEGA_REDWOOD;
            case "mega_pine" -> findType("MEGA_PINE", TreeType.MEGA_REDWOOD);
            case "birch", "birch_bees_0002", "birch_bees_002", "birch_bees_005", "birch_bees_0002_leaf_litter", "birch_leaf_litter" -> TreeType.BIRCH;
            case "super_birch_bees", "super_birch_bees_0002" -> TreeType.TALL_BIRCH;
            case "mega_jungle_tree" -> TreeType.JUNGLE;
            case "jungle_tree_no_vine" -> TreeType.SMALL_JUNGLE;
            case "jungle_tree" -> TreeType.COCOA_TREE;
            case "jungle_bush" -> TreeType.JUNGLE_BUSH;
            case "huge_red_mushroom" -> TreeType.RED_MUSHROOM;
            case "huge_brown_mushroom" -> TreeType.BROWN_MUSHROOM;
            case "swamp_oak" -> TreeType.SWAMP;
            case "acacia" -> TreeType.ACACIA;
            case "dark_oak", "dark_oak_leaf_litter" -> TreeType.DARK_OAK;
            case "crimson_fungus", "crimson_fungus_planted" -> TreeType.CRIMSON_FUNGUS;
            case "warped_fungus", "warped_fungus_planted" -> TreeType.WARPED_FUNGUS;
            case "azalea_tree" -> TreeType.AZALEA;
            case "mangrove" -> TreeType.MANGROVE;
            case "tall_mangrove" -> TreeType.TALL_MANGROVE;
            case "cherry", "cherry_bees_005" -> TreeType.CHERRY;
            case "pale_oak", "pale_oak_bonemeal" -> findType("PALE_OAK", TreeType.TREE);
            case "pale_oak_creaking" -> findType("PALE_OAK_CREAKING", TreeType.TREE);
            case "poplar", "poplar_leaf_litter" -> findType("POPLAR", TreeType.TREE);
            case "red_poplar", "red_poplar_leaf_litter" -> findType("RED_POPLAR", findType("POPLAR", TreeType.TREE));
            case "orange_poplar", "orange_poplar_leaf_litter" -> findType("ORANGE_POPLAR", findType("POPLAR", TreeType.TREE));
            case "yellow_poplar", "yellow_poplar_leaf_litter" -> findType("YELLOW_POPLAR", findType("POPLAR", TreeType.TREE));
            default -> TreeType.TREE;
        };
    }

    private static TreeType findType(String name, TreeType fallback) {
        for (TreeType type : TREE_TYPES) {
            if (type.name().equals(name)) {
                return type;
            }
        }
        return fallback;
    }

    public static void runWithoutBlockCapture(Object level, Runnable generate) {
        Object data = captureData(level);
        boolean captureTree = isCapturingTreeGeneration(data);
        boolean captureBlocks = VersionHelper.hasFoliaPatch
                ? RegionizedWorldDataProxy.INSTANCE.isCapturingBlockStates(data)
                : LevelProxy.INSTANCE.isCapturingBlockStates(data);
        if (!captureTree && !captureBlocks) {
            generate.run();
            return;
        }

        // Bone meal can enable both captures. Templates need live block entities while placing their blocks.
        try {
            setCaptureTreeGeneration(data, false);
            setCaptureBlockStates(data, false);
            generate.run();
        } finally {
            setCaptureBlockStates(data, captureBlocks);
            setCaptureTreeGeneration(data, captureTree);
        }
    }

    public static void growTree(Object level, Object pos, TreeType type, boolean bonemeal, BooleanSupplier generate) {
        Object data = captureData(level);
        boolean outerCapture = isCapturingTreeGeneration(data);
        Map<Object, Object> captured = VersionHelper.hasFoliaPatch
                ? RegionizedWorldDataProxy.INSTANCE.getCapturedBlockStates(data)
                : LevelProxy.INSTANCE.getCapturedBlockStates(data);

        // Keep existing snapshots out of this tree's event and restore them even if generation fails.
        Map<Object, Object> previous = null;
        if (!captured.isEmpty()) {
            previous = new LinkedHashMap<>(captured);
            captured.clear();
        }
        if (!outerCapture) {
            setCaptureTreeGeneration(data, true);
        }
        StructureGrowEvent event;
        boolean keepCaptured = false;
        try {
            if (!generate.getAsBoolean() || captured.isEmpty()) {
                return;
            }
            // Bone meal already owns the capture and will fire both events with the original player.
            if (outerCapture) {
                if (VersionHelper.hasFoliaPatch) {
                    SaplingBlockProxy.INSTANCE.getRegionTreeType().set(type);
                } else if (VersionHelper.hasLeafPatch) {
                    SaplingBlockProxy.INSTANCE.setLeafTreeType(type);
                } else {
                    SaplingBlockProxy.INSTANCE.setTreeType(type);
                }
                keepCaptured = true;
                return;
            }
            event = createEvent(level, pos, type, bonemeal, captured);
        } finally {
            if (!outerCapture) {
                setCaptureTreeGeneration(data, false);
            }
            if (!keepCaptured) {
                captured.clear();
            }
            if (previous != null) {
                previous.putAll(captured);
                captured.clear();
                captured.putAll(previous);
            }
        }
        if (!EventUtils.fireAndCheckCancel(event)) {
            for (Object snapshot : event.getBlocks()) {
                placeSnapshot(level, pos, snapshot);
            }
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked", "UnstableApiUsage"})
    private static StructureGrowEvent createEvent(Object level, Object pos, TreeType type, boolean bonemeal, Map<Object, Object> captured) {
        Location location = new Location(LevelProxy.INSTANCE.getWorld(level), Vec3iProxy.INSTANCE.getX(pos), Vec3iProxy.INSTANCE.getY(pos), Vec3iProxy.INSTANCE.getZ(pos));
        return new StructureGrowEvent(location, type, bonemeal, null, (List) new ArrayList<>(captured.values()));
    }

    private static Object captureData(Object level) {
        return VersionHelper.hasFoliaPatch ? LevelProxy.INSTANCE.getCurrentWorldData(level) : level;
    }

    private static boolean isCapturingTreeGeneration(Object data) {
        return VersionHelper.hasFoliaPatch
                ? RegionizedWorldDataProxy.INSTANCE.isCapturingTreeGeneration(data)
                : LevelProxy.INSTANCE.isCapturingTreeGeneration(data);
    }

    private static void setCaptureBlockStates(Object data, boolean capture) {
        if (VersionHelper.hasFoliaPatch) {
            RegionizedWorldDataProxy.INSTANCE.setCaptureBlockStates(data, capture);
        } else {
            LevelProxy.INSTANCE.setCaptureBlockStates(data, capture);
        }
    }

    private static void setCaptureTreeGeneration(Object data, boolean capture) {
        if (VersionHelper.hasFoliaPatch) {
            RegionizedWorldDataProxy.INSTANCE.setCaptureTreeGeneration(data, capture);
        } else {
            LevelProxy.INSTANCE.setCaptureTreeGeneration(data, capture);
        }
    }

    private static void placeSnapshot(Object level, Object pos, Object snapshot) {
        if (VersionHelper.hasPaperPatch && VersionHelper.isOrAbove1_21_5) {
            CraftBlockStateProxy.INSTANCE.place(snapshot, CraftBlockStateProxy.INSTANCE.getFlags(snapshot));
        } else if (CapturedBlockStateProxy.CLASS.isInstance(snapshot)) {
            CapturedBlockStateProxy.INSTANCE.updatedTree(snapshot);
        } else {
            CraftBlockStateProxy.INSTANCE.update(snapshot, true);
        }
        if (VersionHelper.hasPaperPatch && VersionHelper.isOrAbove1_21_2) {
            ServerLevelProxy.INSTANCE.checkCapturedTreeStateForObserverNotify$1(level, pos, snapshot);
        } else if (VersionHelper.hasPaperPatch && VersionHelper.isOrAbove1_20_1) {
            LevelProxy.INSTANCE.checkCapturedTreeStateForObserverNotify(level, pos, snapshot);
        }
    }
}
