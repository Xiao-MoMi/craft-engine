package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.block.BukkitBlockManager;
import net.momirealms.craftengine.bukkit.font.BukkitFontManager;
import net.momirealms.craftengine.bukkit.item.BukkitItemManager;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.BlockStateWrapper;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.font.BitmapImage;
import net.momirealms.craftengine.core.item.ItemDefinition;
import net.momirealms.craftengine.core.pack.allocator.IdAllocator;
import net.momirealms.craftengine.core.pack.allocator.VisualBlockStateAllocator;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.Suggestion;
import net.momirealms.craftengine.core.plugin.command.parser.StringParser;
import net.momirealms.craftengine.core.util.FileUtils;
import net.momirealms.craftengine.core.util.Key;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

public final class CleanCacheCommand extends BukkitCommandFeature {
    private static final List<Suggestion> TYPES = List.of("custom_model_data", "custom_block_states", "visual_block_states", "font", "all").stream().map(Suggestion::suggestion).toList();

    public CleanCacheCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .optional("type", StringParser.SINGLE, (context, input) -> TYPES)
                .handler(context -> {
                    CommandSourceStack source = context.source();
                    if (this.plugin().isReloading()) {
                        context.fail(Component.text("The plugin is reloading. Please wait until the process is complete."));
                        return;
                    }
                    String type = context.getOrDefault("type", "all");
                    switch (type) {
                        case "custom_model_data" -> this.handleCustomModelData(source);
                        case "font", "images" -> this.handleFont(source);
                        case "custom_block_states" -> this.handleCustomBlockState(source);
                        case "visual_block_states" -> this.handleVisualBlockState(source);
                        case "all" -> {
                            this.handleCustomModelData(source);
                            this.handleFont(source);
                            this.handleCustomBlockState(source);
                            this.handleVisualBlockState(source);
                        }
                    }
                });
    }

    @Override
    public String getFeatureID() {
        return "clean_cache";
    }

    private void handleVisualBlockState(CommandSourceStack source) {
        BukkitBlockManager instance = BukkitBlockManager.instance();
        Set<BlockStateWrapper> ids = new HashSet<>();
        for (BlockDefinition blockDefinition : instance.loadedBlocks().values()) {
            for (ImmutableBlockState state : blockDefinition.variantProvider().states()) {
                ids.add(state.visualBlockState());
            }
        }
        VisualBlockStateAllocator visualBlockStateAllocator = instance.visualBlockStateAllocator();
        List<String> removed = visualBlockStateAllocator.cleanupUnusedIds(i -> !ids.contains(i));
        try {
            visualBlockStateAllocator.saveToCache();
        } catch (IOException e) {
            this.plugin().logger().warn("Error while saving visual block states allocation", e);
        }
        for (String id : removed) {
            this.plugin().logger().info("Cleaned unsued block appearance: " + id);
        }
        source.sendMessage("Cleaned " + removed.size() + " unused block state appearances");
    }

    private void handleCustomBlockState(CommandSourceStack source) {
        BukkitBlockManager instance = BukkitBlockManager.instance();
        Set<String> ids = new HashSet<>();
        for (BlockDefinition blockDefinition : instance.loadedBlocks().values()) {
            for (ImmutableBlockState state : blockDefinition.variantProvider().states()) {
                ids.add(state.toString());
            }
        }
        IdAllocator idAllocator = instance.internalIdAllocator();
        List<String> removed = idAllocator.cleanupUnusedIds(i -> !ids.contains(i));
        try {
            idAllocator.saveToCache();
        } catch (IOException e) {
            this.plugin().logger().warn("Error while saving custom block states allocation", e);
        }
        for (String id : removed) {
            this.plugin().logger().info("Cleaned unsued block state: " + id);
        }
        source.sendMessage("Cleaned " + removed.size() + " unused custom block states");
    }

    private void handleFont(CommandSourceStack source) {
        BukkitFontManager instance = this.plugin().fontManager();
        Map<Key, Set<String>> idsMap = new HashMap<>();
        for (BitmapImage image : instance.loadedBitmapImages().values()) {
            Set<String> ids = idsMap.computeIfAbsent(image.font(), k -> new HashSet<>());
            String id = image.id().toString();
            ids.add(id);
            for (int i = 0; i < image.rows(); i++) {
                for (int j = 0; j < image.columns(); j++) {
                    String imageArgs = id + ":" + i + ":" + j;
                    ids.add(imageArgs);
                }
            }
        }
        int total = 0;
        for (Map.Entry<Key, IdAllocator> entry : getAllCachedFont().entrySet()) {
            Key font = entry.getKey();
            Set<String> ids = idsMap.getOrDefault(font, Collections.emptySet());
            List<String> removed = entry.getValue().cleanupUnusedIds(i -> !ids.contains(i));
            try {
                entry.getValue().saveToCache();
            } catch (IOException e) {
                this.plugin().logger().warn("Error while saving codepoint allocation for font " + font.asString(), e);
                return;
            }
            for (String id : removed) {
                this.plugin().logger().info("Cleaned unsued image: " + id);
            }
            total += removed.size();
        }
        source.sendMessage("Cleaned " + total + " unused codepoints");
    }

    private void handleCustomModelData(CommandSourceStack source) {
        BukkitItemManager instance = BukkitItemManager.instance();
        Map<Key, Set<String>> idsMap = new HashMap<>();
        for (ItemDefinition item : instance.loadedItems().values()) {
            Set<String> ids = idsMap.computeIfAbsent(item.clientBoundMaterial(), k -> new HashSet<>());
            ids.add(item.id().asString());
        }
        int total = 0;
        for (Map.Entry<Key, IdAllocator> entry : getAllCachedCustomModelData().entrySet()) {
            Set<String> ids = idsMap.getOrDefault(entry.getKey(), Collections.emptySet());
            List<String> removed = entry.getValue().cleanupUnusedIds(i -> !ids.contains(i));
            total += removed.size();
            try {
                entry.getValue().saveToCache();
            } catch (IOException e) {
                this.plugin().logger().warn("Error while saving custom model data allocation for material " + entry.getKey().asString(), e);
                return;
            }
            for (String id : removed) {
                this.plugin().logger().info("Cleaned unsued item: " + id);
            }
        }
        source.sendMessage("Cleaned " + total + " unused custom model data");
    }

    public Map<Key, IdAllocator> getAllCachedCustomModelData() {
        Path cacheDir = CraftEngine.instance().dataFolderPath().resolve("cache").resolve("custom_model_data");
        if (!Files.exists(cacheDir)) {
            return Map.of();
        }

        Map<Key, IdAllocator> idAllocators = new HashMap<>();
        try (Stream<Path> files = Files.list(cacheDir)) {
            files.filter(this::isJsonFile)
                    .forEach(file -> processIdAllocatorFile("minecraft", file, idAllocators));

        } catch (IOException e) {
            CraftEngine.instance().logger().warn("Failed to process: " + cacheDir.getFileName(), e);
        }

        return idAllocators;
    }

    public Map<Key, IdAllocator> getAllCachedFont() {
        Path cacheDir = CraftEngine.instance().dataFolderPath().resolve("cache").resolve("font");

        try {
            List<Path> namespaces = FileUtils.collectNamespaces(cacheDir);
            Map<Key, IdAllocator> idAllocators = new HashMap<>();

            for (Path namespace : namespaces) {
                processNamespace(namespace, idAllocators);
            }
            return idAllocators;

        } catch (IOException e) {
            CraftEngine.instance().logger().warn("Failed to load cached id allocators from: " + cacheDir, e);
            return Collections.emptyMap();
        }
    }

    private void processNamespace(Path namespace, Map<Key, IdAllocator> idAllocators) {
        if (!Files.isDirectory(namespace)) {
            return;
        }

        try (Stream<Path> files = Files.list(namespace)) {
            files.filter(this::isJsonFile)
                    .forEach(file -> processIdAllocatorFile(namespace.getFileName().toString(), file, idAllocators));

        } catch (IOException e) {
            CraftEngine.instance().logger().warn("Failed to process namespace: " + namespace.getFileName(), e);
        }
    }

    private boolean isJsonFile(Path file) {
        return Files.isRegularFile(file) && file.getFileName().toString().endsWith(".json");
    }

    private void processIdAllocatorFile(String namespaceName, Path file, Map<Key, IdAllocator> idAllocators) {
        try {
            String fileName = FileUtils.pathWithoutExtension(file.getFileName().toString());

            Key font = Key.of(namespaceName, fileName);
            IdAllocator allocator = new IdAllocator(file);
            allocator.loadFromCache();

            idAllocators.put(font, allocator);

        } catch (Exception e) {
            CraftEngine.instance().logger().warn("Failed to load id allocator from: " + file, e);
        }
    }
}
