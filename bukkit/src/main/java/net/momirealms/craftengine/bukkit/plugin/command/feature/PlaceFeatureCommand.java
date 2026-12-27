package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.bukkit.plugin.command.parser.LocationParser;
import net.momirealms.craftengine.bukkit.plugin.command.parser.NamespacedKeyParser;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.bukkit.world.BukkitWorldManager;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.FlagKeys;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.MiscUtils;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.proxy.minecraft.core.BlockPosProxy;
import net.momirealms.craftengine.proxy.minecraft.core.HolderProxy;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerChunkCacheProxy;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerLevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelAccessorProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.levelgen.feature.ConfiguredFeatureProxy;
import org.bukkit.Location;

public final class PlaceFeatureCommand extends BukkitCommandFeature {
    private static final int[][] CHUNK_OFFSETS = {
            {-1, -1}, {0, -1}, {1, -1},
            {-1, 0},  {0, 0},  {1, 0},
            {-1, 1},  {0, 1},  {1, 1}
    };

    public PlaceFeatureCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .playerOnly()
                .flag(FlagKeys.SILENT_FLAG)
                .required("feature", NamespacedKeyParser.INSTANCE, (context, input) -> BukkitWorldManager.instance().cachedConfiguredFeaturesSuggestion())
                .optional("location", LocationParser.INSTANCE)
                .handler(context -> {
                    Key id = KeyUtils.namespacedKeyToKey(context.get("feature"));
                    Object feature = BukkitWorldManager.instance().configuredFeatureHolderById(id);
                    if (feature == null) {
                        this.handleFailure(context, MessageConstants.COMMAND_PLACE_FEATURE_INVALID, Component.text(id.asString()));
                        return;
                    }
                    // 配置特征可以递归放置其他特征，原版 3×3 加载检查不能限定实际写入范围。
                    if (VersionHelper.hasFoliaPatch) {
                        this.handleFailure(context, MessageConstants.COMMAND_REGION_UNAVAILABLE);
                        return;
                    }
                    WorldPosition origin = context.source().position();
                    Location location = context.getOrDefault("location", null);
                    BlockPos pos = location == null
                            ? new BlockPos(MiscUtils.floor(origin.x()), MiscUtils.floor(origin.y()), MiscUtils.floor(origin.z()))
                            : LocationUtils.toBlockPos(location);
                    Object level = origin.world().minecraftWorld();
                    Object configuredFeature = HolderProxy.INSTANCE.value(feature);
                    int chunkX = pos.x >> 4;
                    int chunkZ = pos.z >> 4;
                    for (int[] offset : CHUNK_OFFSETS) {
                        int targetX = chunkX + offset[0];
                        int targetZ = chunkZ + offset[1];
                        if (!LevelProxy.INSTANCE.isLoaded(level, BlockPosProxy.INSTANCE.newInstance(targetX << 4, 0, targetZ << 4))) {
                            this.handleFailure(context, MessageConstants.COMMAND_CHUNK_NOT_LOADED);
                            return;
                        }
                    }
                    Object chunkGenerator = ServerChunkCacheProxy.INSTANCE.getGenerator(ServerLevelProxy.INSTANCE.getChunkSource(level));
                    Object randomSource = LevelAccessorProxy.INSTANCE.getRandom(level);
                    if (ConfiguredFeatureProxy.INSTANCE.place(configuredFeature, level, chunkGenerator, randomSource, LocationUtils.toBlockPos(pos))) {
                        this.handleFeedback(
                                context,
                                MessageConstants.COMMAND_PLACE_FEATURE_SUCCESS,
                                Component.text(id.asString()),
                                Component.text(pos.x),
                                Component.text(pos.y),
                                Component.text(pos.z)
                        );
                    } else {
                        this.handleFailure(context, MessageConstants.COMMAND_PLACE_FEATURE_FAILED);
                    }
                });
    }

    @Override
    public String getFeatureID() {
        return "place_feature";
    }
}
