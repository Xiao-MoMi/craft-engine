package net.momirealms.craftengine.bukkit.plugin.command.debug;

import com.github.benmanes.caffeine.cache.AsyncLoadingCache;
import com.github.benmanes.caffeine.cache.Caffeine;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.bukkit.plugin.command.parser.NamespacedKeyParser;
import net.momirealms.craftengine.bukkit.plugin.command.parser.WorldParser;
import net.momirealms.craftengine.core.pack.Identifier;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.Suggestion;
import net.momirealms.craftengine.core.plugin.command.parser.NumberParser;
import net.momirealms.craftengine.core.util.FileUtils;
import net.momirealms.craftengine.core.util.NBTUtils;
import net.momirealms.sparrow.nbt.CompoundTag;
import net.momirealms.sparrow.nbt.DoubleTag;
import net.momirealms.sparrow.nbt.ListTag;
import net.momirealms.sparrow.nbt.Tag;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class DebugOptimizeFurnitureStructureCommand extends BukkitCommandFeature {
    private final Set<Path> pending = ConcurrentHashMap.newKeySet();
    private final AsyncLoadingCache<Path, List<Suggestion>> structures;

    public DebugOptimizeFurnitureStructureCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
        this.structures = Caffeine.newBuilder()
                .executor(plugin.scheduler().async())
                .refreshAfterWrite(Duration.ofSeconds(10))
                .expireAfterAccess(Duration.ofMinutes(5))
                .buildAsync(DebugOptimizeFurnitureStructureCommand::snapshot);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .required("world", WorldParser.INSTANCE)
                .required("file", NamespacedKeyParser.INSTANCE, (context, input) -> {
                    World world = context.get("world");
                    Path generated = world.getWorldFolder().toPath().resolve("generated");
                    return this.structures.get(generated).getNow(List.of());
                })
                .optional("y-offset", NumberParser.doubleParser())
                .handler(context -> {
                    World world = context.get("world");
                    NamespacedKey file = context.get("file");
                    double offset = context.getOrDefault("y-offset", 0d);
                    Path generated = world.getWorldFolder().toPath().resolve("generated");
                    CommandSourceStack source = context.source();
                    source.sendMessage(DebugCommandOutput.title("Optimize Furniture Structure"));
                    source.sendMessage(DebugCommandOutput.value("Structure", file));
                    source.sendMessage(DebugCommandOutput.value("Y offset", offset));
                    Path filePath = resolveStructure(generated, file);
                    if (filePath == null) {
                        context.fail(DebugCommandOutput.error("Structure file not found"));
                        return;
                    }
                    if (!this.pending.add(filePath)) {
                        context.fail(DebugCommandOutput.error("Structure is already being optimized"));
                        return;
                    }
                    try {
                        this.plugin().scheduler().executeAsync(() -> this.optimize(source, generated, file, filePath, offset));
                    } catch (RuntimeException e) {
                        this.pending.remove(filePath);
                        throw e;
                    }
                });
    }

    private void optimize(CommandSourceStack source, Path generated, NamespacedKey file, Path path, double offset) {
        try {
            if (!path.equals(resolveStructure(generated, file))) {
                throw new IOException("Structure path changed before reading");
            }
            CompoundTag structure;
            try (InputStream input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
                structure = NBTUtils.readCompressed(input);
            }
            int count = optimizeEntities(structure, offset);
            if (count == 0) {
                this.runForSender(source, () -> source.sendMessage(DebugCommandOutput.info("No furniture entities required changes")));
                return;
            }
            if (!path.equals(resolveStructure(generated, file))) {
                throw new IOException("Structure path changed before writing");
            }
            NBTUtils.writeCompressedAtomically(structure, path);
            this.runForSender(source, () -> {
                source.sendMessage(DebugCommandOutput.success("Optimized furniture structure"));
                source.sendMessage(DebugCommandOutput.value("Modified entities", count));
            });
        } catch (IOException | RuntimeException e) {
            this.plugin().logger().error("Cannot optimize structure " + path, e);
            this.runForSender(source, () -> source.sendMessage(DebugCommandOutput.error("Could not optimize structure, see console")));
        } finally {
            this.pending.remove(path);
        }
    }

    private static int optimizeEntities(CompoundTag structure, double offset) throws IOException {
        ListTag entities = structure.getList("entities");
        if (entities == null) {
            throw new IOException("Structure has no entity list");
        }
        int count = 0;
        ListTag toSave = new ListTag();
        for (Tag tag : entities) {
            CompoundTag entity = (CompoundTag) tag;
            if (entity.get("nbt") instanceof CompoundTag nbt && nbt.get("BukkitValues") instanceof CompoundTag values) {
                if (values.containsKey("craftengine:collision")) {
                    count++;
                    continue;
                }
                if (offset != 0 && values.containsKey("craftengine:furniture_id")) {
                    ListTag pos = (ListTag) entity.get("pos");
                    pos.set(1, new DoubleTag(pos.getDouble(1) + offset));
                    count++;
                }
            }
            toSave.add(entity);
        }
        if (count != 0) {
            structure.put("entities", toSave);
        }
        return count;
    }

    @Override
    public String getFeatureID() {
        return "debug_optimize_furniture_structure";
    }

    private static List<Suggestion> snapshot(Path generated) {
        try {
            return findStructures(generated).stream().map(Suggestion::suggestion).toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    public static List<String> findStructures(Path generated) throws IOException {
        List<String> structures = new ArrayList<>();
        FileUtils.visitFiles(generated, false, (file, attrs) -> {
            if (!attrs.isRegularFile() || attrs.isOther()) {
                return;
            }
            String name = file.getFileName().toString();
            if (!name.endsWith(".nbt") || name.length() == 4) {
                return;
            }
            Path relative = generated.relativize(file);
            if (relative.getNameCount() < 3 || !relative.getName(1).toString().equals("structures")) {
                return;
            }
            String namespace = relative.getName(0).toString();
            String path = relative.subpath(2, relative.getNameCount()).toString().replace(relative.getFileSystem().getSeparator(), "/");
            String key = path.substring(0, path.length() - 4);
            if (validPath(namespace, key)) {
                structures.add(namespace + ":" + key);
            }
        });
        return structures;
    }

    @Nullable
    private static Path resolveStructure(Path generated, NamespacedKey file) {
        if (!validPath(file.getNamespace(), file.getKey())) {
            return null;
        }
        Path relative = generated.getFileSystem().getPath(file.getNamespace(), "structures", file.getKey() + ".nbt");
        // 执行时重新验证各级目录，拒绝快照更新后出现的符号链接和 Windows 目录联接。
        try {
            Path path = generated;
            for (Path segment : relative) {
                BasicFileAttributes attrs = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                if (!attrs.isDirectory() || attrs.isOther()) {
                    return null;
                }
                path = path.resolve(segment);
            }
            BasicFileAttributes attrs = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            return attrs.isRegularFile() && !attrs.isOther() ? path : null;
        } catch (IOException e) {
            return null;
        }
    }

    private static boolean validPath(String namespace, String key) {
        if (!Identifier.isValidNamespace(namespace) || namespace.isEmpty() || namespace.equals(".") || namespace.equals("..") || !Identifier.isValidPath(key)) {
            return false;
        }
        for (String segment : key.split("/", -1)) {
            if (segment.isEmpty() || segment.equals(".") || segment.equals("..")) {
                return false;
            }
        }
        return true;
    }
}
