package net.momirealms.craftengine.bukkit.block.behavior;

import net.momirealms.antigrieflib.Flag;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.bukkit.util.ParticleUtils;
import net.momirealms.craftengine.bukkit.util.RegistryUtils;
import net.momirealms.craftengine.bukkit.util.TreeGrowthUtils;
import net.momirealms.craftengine.bukkit.world.BukkitWorldManager;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.UpdateFlags;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviorFactory;
import net.momirealms.craftengine.core.block.behavior.BonemealableBlock;
import net.momirealms.craftengine.core.block.behavior.RandomTickBlock;
import net.momirealms.craftengine.core.block.property.IntegerProperty;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.ItemKeys;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.ConfigKeys;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.ItemUtils;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.core.util.random.RandomUtils;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.proxy.minecraft.core.BlockPosProxy;
import net.momirealms.craftengine.proxy.minecraft.core.HolderProxy;
import net.momirealms.craftengine.proxy.minecraft.core.Vec3iProxy;
import net.momirealms.craftengine.proxy.minecraft.core.particles.ParticleTypesProxy;
import net.momirealms.craftengine.proxy.minecraft.server.MinecraftServerProxy;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerChunkCacheProxy;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerLevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.*;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BlocksProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BonemealableBlockProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.chunk.ChunkGeneratorProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.levelgen.RandomStateProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.levelgen.densityfunction.SamplerContextProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.levelgen.feature.ConfiguredFeatureProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.levelgen.structure.BoundingBoxProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.levelgen.structure.StructureProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.levelgen.structure.StructureStartProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.material.FluidStateProxy;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.TreeType;
import org.bukkit.World;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

@SuppressWarnings("DuplicatedCode")
public final class SaplingBlockBehavior extends BukkitBlockBehavior implements BonemealableBlock, RandomTickBlock {
    public static final BlockBehaviorFactory<SaplingBlockBehavior> FACTORY = new Factory();
    public final @Nullable Key feature;
    public final @Nullable Key structure;
    private final TreeType treeType;
    public final IntegerProperty stageProperty;
    public final double boneMealSuccessChance;
    public final float growSpeed;
    public final int lightRequirement;
    public final int maxLightRequirement;

    private SaplingBlockBehavior(
            BlockDefinition block,
            @Nullable Key feature,
            @Nullable Key structure,
            IntegerProperty stageProperty,
            double boneMealSuccessChance,
            float growSpeed,
            int lightRequirement,
            int maxLightRequirement
    ) {
        super(block);
        this.feature = feature;
        this.structure = structure;
        this.treeType = TreeGrowthUtils.treeType(feature);
        this.stageProperty = stageProperty;
        this.boneMealSuccessChance = boneMealSuccessChance;
        this.growSpeed = growSpeed;
        this.lightRequirement = lightRequirement;
        this.maxLightRequirement = maxLightRequirement;
    }

    @Override
    public boolean canRandomlyTick(ImmutableBlockState state) {
        return true;
    }

    @Override
    public void randomTick(Object thisBlock, Object[] args) {
        Object world = args[1];
        Object blockPos = args[2];
        Object blockState = args[0];
        Object aboveBlockPos = LocationUtils.above(blockPos);
        int brightness = LevelReaderProxy.INSTANCE.getMaxLocalRawBrightness(world, aboveBlockPos);
        if (brightness >= this.lightRequirement && brightness <= this.maxLightRequirement && RandomUtils.generateRandomFloat(0, 1) < this.growSpeed) {
            this.increaseStage(world, blockPos, blockState, args[3], false);
        }
    }

    private void increaseStage(Object world, Object blockPos, Object blockState, Object randomSource, boolean bonemeal) {
        ImmutableBlockState customState = BlockStateUtils.getNullableCustomBlockState(blockState);
        if (customState == null || customState.isEmpty()) {
            return;
        }
        int currentStage = customState.get(this.stageProperty);
        if (currentStage != this.stageProperty.max) {
            ImmutableBlockState nextStage = customState.cycle(this.stageProperty);
            World bukkitWorld = LevelProxy.INSTANCE.getWorld(world);
            int x = Vec3iProxy.INSTANCE.getX(blockPos);
            int y = Vec3iProxy.INSTANCE.getY(blockPos);
            int z = Vec3iProxy.INSTANCE.getZ(blockPos);
            CraftEngineBlocks.place(new Location(bukkitWorld, x, y, z), nextStage, UpdateFlags.UPDATE_NONE, false);
        } else {
            TreeGrowthUtils.growTree(world, blockPos, this.treeType, bonemeal, () -> this.generateTree(world, blockPos, randomSource));
        }
    }

    private boolean generateTree(Object level, Object blockPos, Object randomSource) {
        if (this.feature != null) {
            Object holder = BukkitWorldManager.instance().configuredFeatureHolderById(this.feature);
            if (holder == null) {
                CraftEngine.instance().logger().warn("Configured feature not found: " + this.feature);
                return false;
            }
            Object chunkGenerator = ServerChunkCacheProxy.INSTANCE.getGenerator(ServerLevelProxy.INSTANCE.getChunkSource(level));
            Object configuredFeature = HolderProxy.INSTANCE.value(holder);
            Object fluidState = BlockGetterProxy.INSTANCE.getFluidState(level, blockPos);
            Object legacyState = FluidStateProxy.INSTANCE.createLegacyBlock(fluidState);
            LevelWriterProxy.INSTANCE.setBlock(level, blockPos, legacyState, UpdateFlags.UPDATE_CLIENTS);
            return ConfiguredFeatureProxy.INSTANCE.place(configuredFeature, level, chunkGenerator, randomSource, blockPos);
        } else if (this.structure != null) {
            Object structureHolder = BukkitWorldManager.instance().structureHolderById(this.structure);
            if (structureHolder == null) {
                CraftEngine.instance().logger().warn("Structure not found: " + this.structure);
                return false;
            }
            Object structure = HolderProxy.INSTANCE.value(structureHolder);
            Object dimension = LevelProxy.INSTANCE.getDimension(level);
            Object registryAccess = RegistryUtils.getRegistryAccess();
            Object chunkSource = ServerLevelProxy.INSTANCE.getChunkSource(level);
            Object chunkGenerator = ServerChunkCacheProxy.INSTANCE.getGenerator(chunkSource);
            Object biomeSource = ChunkGeneratorProxy.INSTANCE.getBiomeSource(chunkGenerator);
            Object randomState = ServerChunkCacheProxy.INSTANCE.randomState(chunkSource);
            Object manager = MinecraftServerProxy.INSTANCE.getStructureTemplateManager(MinecraftServerProxy.INSTANCE.getServer());
            long seed = ServerLevelProxy.INSTANCE.getSeed(level);
            int x = BlockPosProxy.INSTANCE.getX(blockPos);
            int z = BlockPosProxy.INSTANCE.getZ(blockPos);
            Object chunkPos = ChunkPosProxy.INSTANCE.newInstance(x >> 4, z >> 4);
            Object start;
            if (VersionHelper.isOrAbove26_3) {
                Object sampler = RandomStateProxy.INSTANCE.createClimateSampler(randomState, SamplerContextProxy.EMPTY_UNCACHED);
                if (VersionHelper.isOrAbove26_4) {
                    start = StructureProxy.INSTANCE.generate26_4(
                            structure,
                            structureHolder,
                            dimension,
                            registryAccess,
                            chunkGenerator,
                            biomeSource,
                            sampler,
                            randomState,
                            manager,
                            seed,
                            chunkPos,
                            level,
                            b -> true
                    );
                } else {
                    start = StructureProxy.INSTANCE.generate26_3(
                            structure,
                            structureHolder,
                            dimension,
                            registryAccess,
                            chunkGenerator,
                            biomeSource,
                            sampler,
                            randomState,
                            manager,
                            seed,
                            chunkPos,
                            0,
                            level,
                            b -> true
                    );
                }
            } else if (VersionHelper.isOrAbove1_21_4) {
                start = StructureProxy.INSTANCE.generate$1(
                        structure,
                        structureHolder,
                        dimension,
                        registryAccess,
                        chunkGenerator,
                        biomeSource,
                        randomState,
                        manager,
                        seed,
                        chunkPos,
                        0,
                        level,
                        b -> true
                );
            } else {
                start = StructureProxy.INSTANCE.generate$0(
                        structure,
                        registryAccess,
                        chunkGenerator,
                        biomeSource,
                        randomState,
                        manager,
                        seed,
                        chunkPos,
                        0,
                        level,
                        b -> true
                );
            }
            if (VersionHelper.isOrAbove26_4 ? start == null : !StructureStartProxy.INSTANCE.isValid(start)) {
                return false;
            }
            Object boundingBox = StructureStartProxy.INSTANCE.getBoundingBox(start);
            int minX = BoundingBoxProxy.INSTANCE.getMinX(boundingBox);
            int minZ = BoundingBoxProxy.INSTANCE.getMinZ(boundingBox);
            int maxX = BoundingBoxProxy.INSTANCE.getMaxX(boundingBox);
            int maxZ = BoundingBoxProxy.INSTANCE.getMaxZ(boundingBox);
            Object chunkMin = ChunkPosProxy.INSTANCE.newInstance(minX >> 4, minZ >> 4);
            Object chunkMax = ChunkPosProxy.INSTANCE.newInstance(maxX >> 4, maxZ >> 4);
            if (ChunkPosProxy.INSTANCE.rangeClosed(chunkMin, chunkMax).anyMatch(c -> !canPlaceInChunk(level, c))) {
                return false;
            }
            LevelWriterProxy.INSTANCE.setBlock(level, blockPos, BlocksProxy.AIR$defaultState, UpdateFlags.UPDATE_CLIENTS);
            ChunkPosProxy.INSTANCE.rangeClosed(chunkMin, chunkMax)
                    .forEach(
                            c -> StructureStartProxy.INSTANCE.placeInChunk(
                                    start,
                                    level,
                                    ServerLevelProxy.INSTANCE.getStructureManager(level),
                                    chunkGenerator,
                                    LevelProxy.INSTANCE.getRandom(level),
                                    BoundingBoxProxy.INSTANCE.newInstance(
                                            ChunkPosProxy.INSTANCE.getMinBlockX(c),
                                            LevelProxy.INSTANCE.getMinY(level),
                                            ChunkPosProxy.INSTANCE.getMinBlockZ(c),
                                            ChunkPosProxy.INSTANCE.getMaxBlockX(c),
                                            LevelProxy.INSTANCE.getMaxY(level) + (VersionHelper.isOrAbove1_21_2 ? 1 : 0),
                                            ChunkPosProxy.INSTANCE.getMaxBlockZ(c)
                                    ),
                                    c
                            )
                    );
            return true;
        }
        return false;
    }

    private static boolean canPlaceInChunk(Object level, Object chunk) {
        if (VersionHelper.hasFoliaPatch && !Bukkit.isOwnedByCurrentRegion(LevelProxy.INSTANCE.getWorld(level), ChunkPosProxy.INSTANCE.getX(chunk), ChunkPosProxy.INSTANCE.getZ(chunk))) {
            return false;
        }
        return LevelProxy.INSTANCE.isLoaded(level, ChunkPosProxy.INSTANCE.getWorldPosition(chunk));
    }

    @Override
    public boolean isBonemealSuccess(Object thisBlock, Object[] args) {
        boolean success = RandomUtils.generateRandomDouble(0d, 1d) < this.boneMealSuccessChance;
        Object level = args[0];
        Object blockPos = args[2];
        Object blockState = args[3];
        Optional<ImmutableBlockState> optionalCustomState = BlockStateUtils.getOptionalCustomBlockState(blockState);
        if (optionalCustomState.isEmpty()) {
            return false;
        }
        ImmutableBlockState customState = optionalCustomState.get();
        boolean sendParticles = false;
        Object visualState = customState.visualBlockState().minecraftState();
        Object visualStateBlock = BlockStateUtils.getBlockOwner(visualState);
        if (BonemealableBlockProxy.CLASS.isInstance(visualStateBlock)) {
            boolean is = BlockStateUtils.isValidBonemealTarget(visualStateBlock, level, blockPos, visualState);
            if (!is) {
                sendParticles = true;
            }
        } else {
            sendParticles = true;
        }
        if (sendParticles) {
            int x = Vec3iProxy.INSTANCE.getX(blockPos);
            int y = Vec3iProxy.INSTANCE.getY(blockPos);
            int z = Vec3iProxy.INSTANCE.getZ(blockPos);
            ParticleUtils.broadcastParticles(level, ParticleTypesProxy.HAPPY_VILLAGER, x + 0.5, y + 0.5, z + 0.5, 15, 0.25, 0.25, 0.25, 1);
        }
        return success;
    }

    @Override
    public boolean isValidBonemealTarget(Object thisBlock, Object[] args) {
        return true;
    }

    @Override
    public void performBonemeal(Object thisBlock, Object[] args) {
        this.increaseStage(args[0], args[2], args[3], args[1], true);
    }

    @SuppressWarnings("DuplicatedCode")
    @Override
    public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        Item item = context.getItem();
        Player player = context.getPlayer();
        if (ItemUtils.isEmpty(item) || !item.vanillaId().equals(ItemKeys.BONE_MEAL) || player == null || player.isAdventureMode())
            return InteractionResult.PASS;
        BlockPos pos = context.getClickedPos();
        net.momirealms.craftengine.core.world.World world = context.getLevel();
        Location location = new Location((World) world.platformWorld(), pos.x, pos.y, pos.z);
        if (!BukkitCraftEngine.instance().antiGriefProvider().test((org.bukkit.entity.Player) player.platformPlayer(), Flag.INTERACT, location)) {
            return InteractionResult.SUCCESS_AND_CANCEL;
        }
        boolean sendSwing = false;
        Object visualState = state.visualBlockState().minecraftState();
        Object visualStateBlock = BlockStateUtils.getBlockOwner(visualState);
        if (BonemealableBlockProxy.CLASS.isInstance(visualStateBlock)) {
            boolean is = BlockStateUtils.isValidBonemealTarget(visualStateBlock, world.minecraftWorld(), LocationUtils.toBlockPos(pos), visualState);
            if (!is) {
                sendSwing = true;
            }
        } else {
            sendSwing = true;
        }
        if (sendSwing) {
            player.swingHand(context.getHand());
        }
        return InteractionResult.SUCCESS;
    }

    private static class Factory implements BlockBehaviorFactory<SaplingBlockBehavior> {
        private static final String[] FEATURE = ConfigKeys.of("feature|configured_feature");
        private static final String[] SUCCESS_CHANCE = ConfigKeys.of("bone_meal_success_chance");
        private static final String[] GROW_SPEED = ConfigKeys.of("grow_speed");
        private static final String[] LIGHT_REQUIREMENT = ConfigKeys.of("light_requirement");
        private static final String[] MAX_LIGHT_REQUIREMENT = ConfigKeys.of("max_light_requirement");

        @Override
        public SaplingBlockBehavior create(BlockDefinition block, ConfigSection section) {
            Key structure = section.getIdentifier("structure");
            Key feature = structure == null ? section.getNonNullIdentifier(FEATURE) : null;
            return new SaplingBlockBehavior(
                    block,
                    feature,
                    structure,
                    (IntegerProperty) BlockBehaviorFactory.getProperty(section.path(), block, "stage", Integer.class),
                    section.getDouble(SUCCESS_CHANCE, 0.45d),
                    section.getFloat(GROW_SPEED, 1.0f / 7.0f),
                    section.getInt(LIGHT_REQUIREMENT, 9),
                    section.getInt(MAX_LIGHT_REQUIREMENT, 15)
            );
        }
    }
}
