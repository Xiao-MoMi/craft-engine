package net.momirealms.craftengine.bukkit.compatibility.worldedit;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.bukkit.WorldEditPlugin;
import com.sk89q.worldedit.bukkit.adapter.BukkitImplAdapter;
import com.sk89q.worldedit.event.extent.EditSessionEvent;
import com.sk89q.worldedit.util.concurrency.LazyReference;
import com.sk89q.worldedit.util.eventbus.Subscribe;
import com.sk89q.worldedit.util.lifecycle.SimpleLifecycled;
import com.sk89q.worldedit.world.block.BaseBlock;
import com.sk89q.worldedit.world.block.BlockType;
import com.sk89q.worldedit.world.block.BlockTypes;
import com.sk89q.worldedit.world.registry.BlockMaterial;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import net.momirealms.craftengine.bukkit.block.BukkitBlockManager;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.world.BukkitWorldManager;
import net.momirealms.craftengine.core.block.BlockManager;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.world.CEWorld;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginDisableEvent;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;

@SuppressWarnings("rawtypes")
final class WorldEditIntegration implements Listener {
    private final Reference2IntOpenHashMap<BlockType> stateIds;
    private final SimpleLifecycled<BukkitImplAdapter> adapters;
    private final BukkitImplAdapter original;
    private final BukkitImplAdapter wrapper;

    private WorldEditIntegration(Reference2IntOpenHashMap<BlockType> stateIds, SimpleLifecycled<BukkitImplAdapter> adapters) throws ReflectiveOperationException {
        this.stateIds = stateIds;
        this.adapters = adapters;
        this.original = adapters.value().orElseThrow(() -> new IllegalStateException("WorldEdit has no Bukkit adapter"));
        this.wrapper = WorldEditAdapter.wrap(this.original, this);
    }

    @SuppressWarnings("unchecked")
    static void init() throws ReflectiveOperationException {
        Reference2IntOpenHashMap<BlockType> stateIds = registerBlocks();
        BaseBlock.class.getMethod("getNbt");
        Field field = WorldEditPlugin.class.getDeclaredField("adapter");
        field.setAccessible(true);
        WorldEditPlugin worldEdit = (WorldEditPlugin) Bukkit.getPluginManager().getPlugin("WorldEdit");
        SimpleLifecycled<BukkitImplAdapter> adapters = (SimpleLifecycled<BukkitImplAdapter>) field.get(worldEdit);
        WorldEditIntegration integration = new WorldEditIntegration(stateIds, adapters);
        try {
            WorldEdit.getInstance().getEventBus().register(integration);
            Bukkit.getPluginManager().registerEvents(integration, BukkitCraftEngine.instance().javaPlugin());
            adapters.newValue(integration.wrapper);
        } catch (RuntimeException | LinkageError e) {
            integration.uninstall();
            throw e;
        }
    }

    @SuppressWarnings("deprecation")
    private static Reference2IntOpenHashMap<BlockType> registerBlocks() throws ReflectiveOperationException {
        int count = Config.serverSideBlocks();
        int firstId = BukkitBlockManager.instance().vanillaBlockStateCount();
        Reference2IntOpenHashMap<BlockType> stateIds = new Reference2IntOpenHashMap<>(count);
        stateIds.defaultReturnValue(-1);
        Field material = BlockType.class.getDeclaredField("blockMaterial");
        material.setAccessible(true);
        LazyReference<BlockMaterial> stone = LazyReference.from(BlockTypes.STONE::getMaterial);
        for (int i = 0; i < count; i++) {
            String key = BlockManager.createCustomBlockKey(i).asString();
            BlockType type = BlockType.REGISTRY.get(key);
            if (type == null) {
                type = new BlockType(key, state -> state);
                material.set(type, stone);
                BlockType.REGISTRY.register(key, type);
            }
            stateIds.put(type, firstId + i);
        }
        return stateIds;
    }

    @Nullable
    ImmutableBlockState customState(BlockType type) {
        int id = this.stateIds.getInt(type);
        return id < 0 ? null : BukkitBlockManager.instance().getImmutableBlockState(id);
    }

    @Subscribe
    public void onEditSession(EditSessionEvent event) {
        if (event.getStage() != EditSession.Stage.BEFORE_CHANGE || event.getWorld() == null || !BukkitWorldManager.instance().initialized()) {
            return;
        }
        org.bukkit.World platformWorld = Bukkit.getWorld(event.getWorld().getName());
        if (platformWorld == null) {
            return;
        }
        CEWorld world = BukkitWorldManager.instance().getStorageWorld(platformWorld);
        if (world != null) {
            event.setExtent(new WorldEditExtent(event.getExtent(), world, this));
        }
    }

    @EventHandler
    public void onDisable(PluginDisableEvent event) {
        if (event.getPlugin() == BukkitCraftEngine.instance().javaPlugin() || event.getPlugin() instanceof WorldEditPlugin) {
            this.uninstall();
        }
    }

    private void uninstall() {
        HandlerList.unregisterAll(this);
        WorldEdit.getInstance().getEventBus().unregister(this);
        if (this.adapters.value().orElse(null) == this.wrapper) {
            this.adapters.newValue(this.original);
        }
    }
}
