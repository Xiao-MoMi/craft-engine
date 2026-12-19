package net.momirealms.craftengine.core.pack.bedrock.block;

import net.momirealms.craftengine.core.block.BlockRegistryMirror;
import net.momirealms.craftengine.core.block.BlockStateWrapper;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.network.NetworkManager;
import net.momirealms.craftengine.core.util.Key;

import java.io.IOException;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.function.Function;

final class VanillaBlockOverrides {
    private VanillaBlockOverrides() {
    }

    static List<WorldBlockPlan.VanillaOverride> plan(CraftEngine plugin,
                                                     JavaBlockModelResolver models,
                                                     List<WorldBlockSource> customBlocks,
                                                     Function<BlockStateWrapper, WorldBlockPlan.VanillaProperties> properties) {
        int vanillaCount = plugin.blockManager().vanillaBlockStateCount();
        BitSet occupied = new BitSet(vanillaCount);
        for (WorldBlockSource custom : customBlocks) {
            if (custom.visual() != null) {
                occupied.set(custom.visual().registryId());
            }
        }

        NetworkManager network = plugin.networkManager();
        BitSet seenClientStates = new BitSet(vanillaCount);
        List<WorldBlockPlan.VanillaOverride> overrides = new ArrayList<>();
        for (int id = 0; id < vanillaCount; id++) {
            BlockStateWrapper state = BlockRegistryMirror.byId(id);
            Key block = state.ownerId();
            if (!block.isMinecraftNamespace() || occupied.get(id)) {
                continue;
            }
            int clientId = network.remapBlockState(id, false);
            // 多个原版状态可能发给客户端同一个状态，例如不同年龄的甘蔗
            if (occupied.get(clientId) || seenClientStates.get(clientId)) {
                continue;
            }
            BlockStateWrapper clientState = BlockRegistryMirror.byId(clientId);
            if (!block.equals(clientState.ownerId())) {
                continue;
            }
            seenClientStates.set(clientId);
            try {
                JavaBlockModelResolver.VanillaModelSelection model = models.selectVanillaOverride(clientState);
                if (model != null) {
                    overrides.add(new WorldBlockPlan.VanillaOverride(clientState, properties.apply(clientState), model));
                }
            } catch (IOException | UnsupportedOperationException exception) {
                plugin.logger().warn("Skipped Bedrock vanilla model for " + state.getAsString() + ": " + exception.getLocalizedMessage());
            }
        }
        return overrides;
    }
}
