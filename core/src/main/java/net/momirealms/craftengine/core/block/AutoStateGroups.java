package net.momirealms.craftengine.core.block;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.Sets;
import net.momirealms.craftengine.core.registry.BuiltInRegistries;
import net.momirealms.craftengine.core.registry.Registries;
import net.momirealms.craftengine.core.registry.WritableRegistry;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.ResourceKey;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.Predicate;

public final class AutoStateGroups {
    private static final Map<Key, AutoStateGroup> ALIASES = new HashMap<>();
    private static final Predicate<BlockStateWrapper> ANY = state -> true;
    private static final Predicate<BlockStateWrapper> WATERLOGGED = state -> state.getProperty("waterlogged");
    private static final Predicate<BlockStateWrapper> DRY = WATERLOGGED.negate();
    private static final Set<Key> NON_TINTABLE_LEAVES_BLOCKS = Set.of(
            BlockKeys.AZALEA_LEAVES,
            BlockKeys.FLOWERING_AZALEA_LEAVES,
            BlockKeys.CHERRY_LEAVES,
            BlockKeys.PALE_OAK_LEAVES,
            BlockKeys.RED_POPLAR_LEAVES,
            BlockKeys.ORANGE_POPLAR_LEAVES,
            BlockKeys.YELLOW_POPLAR_LEAVES,
            BlockKeys.SPRUCE_LEAVES,
            BlockKeys.BIRCH_LEAVES
    );
    private static final Set<Key> TINTABLE_LEAVES_BLOCKS = Set.of(BlockKeys.OAK_LEAVES, BlockKeys.JUNGLE_LEAVES, BlockKeys.ACACIA_LEAVES, BlockKeys.DARK_OAK_LEAVES, BlockKeys.MANGROVE_LEAVES);
    private static final Set<Key> LEAVES_BLOCKS = Set.copyOf(Sets.union(NON_TINTABLE_LEAVES_BLOCKS, TINTABLE_LEAVES_BLOCKS));
    private static final Set<Key> SAPLING_BLOCKS = Set.of(
            BlockKeys.OAK_SAPLING,
            BlockKeys.SPRUCE_SAPLING,
            BlockKeys.BIRCH_SAPLING,
            BlockKeys.JUNGLE_SAPLING,
            BlockKeys.ACACIA_SAPLING,
            BlockKeys.DARK_OAK_SAPLING,
            BlockKeys.CHERRY_SAPLING,
            BlockKeys.PALE_OAK_SAPLING,
            BlockKeys.POPLAR_SAPLING
    );

    public static final AutoStateGroup NON_TINTABLE_LEAVES = register(Key.ce("non_tintable_leaves"), NON_TINTABLE_LEAVES_BLOCKS, DRY, "no_tint_leaves", "leaves_no_tint");
    public static final AutoStateGroup WATERLOGGED_NON_TINTABLE_LEAVES = register(Key.ce("waterlogged_non_tintable_leaves"), NON_TINTABLE_LEAVES_BLOCKS, WATERLOGGED, "waterlogged_no_tint_leaves", "waterlogged_leaves_no_tint");
    public static final AutoStateGroup TINTABLE_LEAVES = register(Key.ce("tintable_leaves"), TINTABLE_LEAVES_BLOCKS, DRY);
    public static final AutoStateGroup WATERLOGGED_TINTABLE_LEAVES = register(Key.ce("waterlogged_tintable_leaves"), TINTABLE_LEAVES_BLOCKS, WATERLOGGED);
    public static final AutoStateGroup LEAVES = register(Key.ce("leaves"), LEAVES_BLOCKS, DRY);
    public static final AutoStateGroup WATERLOGGED_LEAVES = register(Key.ce("waterlogged_leaves"), LEAVES_BLOCKS, WATERLOGGED);
    public static final AutoStateGroup LOWER_TRIPWIRE = register(Key.ce("lower_tripwire"), Set.of(BlockKeys.TRIPWIRE), state -> state.getProperty("attached"));
    public static final AutoStateGroup HIGHER_TRIPWIRE = register(Key.ce("higher_tripwire"), Set.of(BlockKeys.TRIPWIRE), state -> !(boolean) state.getProperty("attached"));
    public static final AutoStateGroup NOTE_BLOCK = register(Key.ce("note_block"), Set.of(BlockKeys.NOTE_BLOCK), ANY);
    public static final AutoStateGroup BROWN_MUSHROOM = register(Key.ce("brown_mushroom_block"), Set.of(BlockKeys.BROWN_MUSHROOM_BLOCK), ANY);
    public static final AutoStateGroup RED_MUSHROOM = register(Key.ce("red_mushroom_block"), Set.of(BlockKeys.RED_MUSHROOM_BLOCK), ANY);
    public static final AutoStateGroup MUSHROOM_STEM = register(Key.ce("mushroom_stem"), Set.of(BlockKeys.MUSHROOM_STEM), ANY);
    public static final AutoStateGroup TRIPWIRE = register(Key.ce("tripwire"), Set.of(BlockKeys.TRIPWIRE), ANY);
    public static final AutoStateGroup SUGAR_CANE = register(Key.ce("sugar_cane"), Set.of(BlockKeys.SUGAR_CANE), ANY);
    public static final AutoStateGroup CACTUS = register(Key.ce("cactus"), Set.of(BlockKeys.CACTUS), ANY);
    public static final AutoStateGroup CAVE_VINES = register(Key.ce("cave_vines"), Set.of(BlockKeys.CAVE_VINES), ANY, "cave_vine");
    public static final AutoStateGroup WEEPING_VINES = register(Key.ce("weeping_vines"), Set.of(BlockKeys.WEEPING_VINES), ANY, "weeping_vine");
    public static final AutoStateGroup TWISTING_VINES = register(Key.ce("twisting_vines"), Set.of(BlockKeys.TWISTING_VINES), ANY, "twisting_vine");
    public static final AutoStateGroup KELP = register(Key.ce("kelp"), Set.of(BlockKeys.KELP), ANY);
    public static final AutoStateGroup CHORUS = register(Key.ce("chorus"), Set.of(BlockKeys.CHORUS_PLANT), ANY);
    public static final AutoStateGroup PRESSURE_PLATE = register(Key.ce("pressure_plate"), Set.of(BlockKeys.LIGHT_WEIGHTED_PRESSURE_PLATE, BlockKeys.HEAVY_WEIGHTED_PRESSURE_PLATE), ANY);
    public static final AutoStateGroup DAYLIGHT_DETECTOR = register(Key.ce("daylight_detector"), Set.of(BlockKeys.DAYLIGHT_DETECTOR), ANY);
    public static final AutoStateGroup SAPLING = register(Key.ce("sapling"), SAPLING_BLOCKS, ANY);
    public static final AutoStateGroup MUSHROOM = register(Key.ce("mushroom"), Set.of(BlockKeys.BROWN_MUSHROOM_BLOCK, BlockKeys.RED_MUSHROOM_BLOCK, BlockKeys.MUSHROOM_STEM), ANY);
    public static final AutoStateGroup SOLID = register(Key.ce("solid"), Set.of(BlockKeys.BROWN_MUSHROOM_BLOCK, BlockKeys.RED_MUSHROOM_BLOCK, BlockKeys.MUSHROOM_STEM, BlockKeys.NOTE_BLOCK), ANY);

    private AutoStateGroups() {
    }

    public static void init() {
    }

    public static synchronized AutoStateGroup register(Key key, Set<Key> blocks, Predicate<BlockStateWrapper> predicate, String... aliases) {
        WritableRegistry<AutoStateGroup> registry = (WritableRegistry<AutoStateGroup>) BuiltInRegistries.AUTO_STATE_GROUP;
        if (ALIASES.containsKey(key) || registry.containsKey(key)) {
            throw new IllegalStateException("Duplicate auto-state group '" + key + "'");
        }
        List<String> ids = new ArrayList<>(aliases.length + 1);
        ids.add(configId(key));
        for (String alias : aliases) {
            Key aliasKey = Key.withDefaultNamespace(alias, key.namespace());
            String id = configId(aliasKey);
            if (ids.contains(id) || ALIASES.containsKey(aliasKey) || registry.containsKey(aliasKey)) {
                throw new IllegalStateException("Duplicate auto-state group alias '" + id + "'");
            }
            ids.add(id);
        }
        AutoStateGroup group = new Definition(key, List.copyOf(ids), Set.copyOf(blocks), Objects.requireNonNull(predicate));
        registry.register(ResourceKey.create(Registries.AUTO_STATE_GROUP.location(), key), group);
        for (int i = 1; i < ids.size(); i++) {
            ALIASES.put(Key.ce(ids.get(i)), group);
        }
        return group;
    }

    @Nullable
    public static synchronized AutoStateGroup byId(Key key) {
        AutoStateGroup group = BuiltInRegistries.AUTO_STATE_GROUP.getValue(key);
        return group != null ? group : ALIASES.get(key);
    }

    public static synchronized List<AutoStateGroup> values() {
        return ImmutableList.copyOf(BuiltInRegistries.AUTO_STATE_GROUP);
    }

    private static String configId(Key key) {
        return key.isCraftEngineNamespace() ? key.value() : key.asString();
    }

    private record Definition(Key key, List<String> ids, Set<Key> blocks, Predicate<BlockStateWrapper> predicate) implements AutoStateGroup {
    }
}
