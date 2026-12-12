package net.momirealms.craftengine.bukkit.compatibility.worldedit;

import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.extension.input.ParserContext;
import com.sk89q.worldedit.internal.registry.InputParser;
import com.sk89q.worldedit.world.block.BaseBlock;
import com.sk89q.worldedit.world.block.BlockType;
import com.sk89q.worldedit.world.block.BlockTypes;
import net.momirealms.craftengine.bukkit.block.BukkitBlockManager;
import net.momirealms.craftengine.core.block.BlockManager;
import net.momirealms.craftengine.core.block.BlockStateWrapper;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.parser.BlockStateParser;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

public final class WorldEditBlockRegister {
    private static boolean init = false;

    private WorldEditBlockRegister() {
    }

    public static void init(boolean isFAWE) {
        if (init) {
            throw new IllegalStateException("WorldEditBlockRegister has already been initialized");
        }
        init = true;
        WorldEdit.getInstance().getBlockFactory().register(new CEBlockParser(isFAWE));
        if (isFAWE) {
            FastAsyncWorldEditDelegate.init();
        } else {
            try {
                WorldEditIntegration.init();
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                CraftEngine.instance().logger().warn("WorldEdit block entity support is unavailable. Only the CraftEngine block parser is enabled.", e);
            }
        }
    }

    public static boolean checkFAWECompatible(String version) {
        BlockType blockType = BlockType.REGISTRY.get("craftengine:custom_0");
        if (blockType != null) { // 通过其他办法兼容直接返回成功
            return true;
        }
        String cleanVersion = version.split("-")[0];
        String[] parts = cleanVersion.split("\\.");
        int first = Integer.parseInt(parts[0]);
        int second = Integer.parseInt(parts[1]);
        return first > 2 || (first == 2 && second >= 13);
    }

    private static final class CEBlockParser extends InputParser<BaseBlock> {
        private final boolean isFAWE;
        private final Set<String> namespaces;

        private CEBlockParser(boolean isFAWE) {
            super(WorldEdit.getInstance());
            this.isFAWE = isFAWE;
            this.namespaces = BukkitBlockManager.instance().namespacesInUse();
        }

        @Override
        public Stream<String> getSuggestions(String input, ParserContext context) {
            if (input.isEmpty() || input.equals(":")) {
                return this.namespaces.stream().map(namespace -> namespace + ":");
            }

            if (input.startsWith(":")) {
                String term = input.substring(1);
                return BlockStateParser.fillSuggestions(term).stream();
            }

            if (!input.contains(":")) {
                String lowerSearch = input.toLowerCase(Locale.ROOT);
                return Stream.concat(this.namespaces.stream().filter(n -> n.startsWith(lowerSearch)).map(n -> n + ":"), BlockStateParser.fillSuggestions(input).stream());
            }
            return BlockStateParser.fillSuggestions(input).stream();
        }

        @Nullable
        @Override
        public BaseBlock parseFromInput(String input, ParserContext context) {
            if (this.isFAWE && input.contains("[]")) {
                return null;
            }
            int colonIndex = input.indexOf(':');
            if (colonIndex < 0 || !this.namespaces.contains(input.substring(0, colonIndex))) {
                return null;
            }
            ImmutableBlockState state = BlockStateParser.deserialize(input);
            BlockStateWrapper custom = state == null ? null : state.customBlockState();
            if (custom == null) {
                return null;
            }
            int internalId = custom.registryId() - BukkitBlockManager.instance().vanillaBlockStateCount();
            BlockType type = BlockTypes.get(BlockManager.createCustomBlockKey(internalId).asString());
            return type == null ? null : type.getDefaultState().toBaseBlock();
        }
    }
}
