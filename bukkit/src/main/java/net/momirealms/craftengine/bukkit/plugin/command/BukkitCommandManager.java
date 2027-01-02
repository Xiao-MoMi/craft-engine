package net.momirealms.craftengine.bukkit.plugin.command;

import net.kyori.adventure.util.Index;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.plugin.command.debug.*;
import net.momirealms.craftengine.bukkit.plugin.command.feature.*;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.plugin.command.AbstractCommandManager;
import net.momirealms.craftengine.core.plugin.command.CommandConfig;
import net.momirealms.craftengine.core.plugin.command.CommandFeature;
import net.momirealms.craftengine.core.plugin.command.CommandTree;
import net.momirealms.craftengine.core.util.VersionHelper;
import org.bukkit.Bukkit;

import java.util.List;

public final class BukkitCommandManager extends AbstractCommandManager {
    private Index<String, CommandFeature> index;
    private boolean initialized;

    public BukkitCommandManager(BukkitCraftEngine plugin) {
        super(plugin);
    }

    @Override
    protected boolean ownsPlayer(Player player) {
        return !VersionHelper.hasFoliaPatch || Bukkit.isOwnedByCurrentRegion(((BukkitServerPlayer) player).platformPlayer());
    }

    public void logLabelConflict(String name, String labels) {
        super.plugin.logger().warn("Command /" + name + " is already registered. CraftEngine registered " + labels);
    }

    public CommandTree commandTree() {
        this.registerDefaultFeatures();
        return super.commandTree;
    }

    @Override
    public synchronized void registerDefaultFeatures() {
        if (this.initialized) {
            return;
        }
        super.registerDefaultFeatures();
        this.initialized = true;
    }

    @Override
    public synchronized void registerFeature(CommandFeature feature, CommandConfig config) {
        if (this.initialized) {
            throw new IllegalStateException("Command features must be registered before the command tree is compiled");
        }
        super.registerFeature(feature, config);
    }

    @Override
    public synchronized void unregisterFeatures() {
        this.initialized = false;
        super.unregisterFeatures();
    }

    @Override
    public Index<String, CommandFeature> features() {
        if (this.index == null) {
            this.index = this.createFeatures();
        }
        return this.index;
    }

    private Index<String, CommandFeature> createFeatures() {
        BukkitCraftEngine plugin = (BukkitCraftEngine) super.plugin;
        return Index.create(CommandFeature::getFeatureID, List.of(
                new ReloadCommand(this, plugin),
                new GetItemCommand(this, plugin),
                new GiveItemCommand(this, plugin),
                new ClearItemCommand(this, plugin),
                new ItemBrowserPlayerCommand(this, plugin),
                new ItemBrowserAdminCommand(this, plugin),
                new SearchRecipePlayerCommand(this, plugin),
                new SearchUsagePlayerCommand(this, plugin),
                new SearchRecipeAdminCommand(this, plugin),
                new SearchUsageAdminCommand(this, plugin),
                new SearchResourceCommand(this, plugin),
                new TestCommand(this, plugin),
                new SetLocaleCommand(this, plugin),
                new SetDisplayEntityViewDistanceScaleCommand(this, plugin),
                new SetEntityCullingDistanceScaleCommand(this, plugin),
                new ToggleEntityCullingCommand(this, plugin),
                new UnsetLocaleCommand(this, plugin),
                new DebugGetBlockStateRegistryIdCommand(this, plugin),
                new DebugInternalBlockStateCommand(this, plugin),
                new DebugExportBlockStateMappingsCommand(this, plugin),
                new DebugGetBlockInternalIdCommand(this, plugin),
                new DebugVisualStateUsageCommand(this, plugin),
                new DebugAutoStateUsageCommand(this, plugin),
                new DebugClearCooldownCommand(this, plugin),
                new DebugPackStatesCommand(this, plugin),
                new DebugExpressionCommand(this, plugin),
                new DebugEntityIdCommand(this, plugin),
                new DebugDimensionCommand(this, plugin),
                new DebugFurnitureCommand(this, plugin),
                new DebugRealStateUsageCommand(this, plugin),
                new DebugItemIdCommand(this, plugin),
                new DebugItemDataCommand(this, plugin),
                new DebugItemComponentCommand(this, plugin),
                new DebugItemSourcesCommand(this, plugin),
                new DebugSetBlockCommand(this, plugin),
                new DebugFillSectionCommand(this, plugin),
                new DebugSpawnFurnitureCommand(this, plugin),
                new DebugTargetBlockCommand(this, plugin),
                new DebugIsSectionInjectedCommand(this, plugin),
                new DebugIsChunkPersistentLoadedCommand(this, plugin),
                new DebugOptimizeFurnitureStructureCommand(this, plugin),
                new TotemAnimationCommand(this, plugin),
                new EnchantCommand(this, plugin),
                new ToastCommand(this, plugin),
                new EnableResourceCommand(this, plugin),
                new DisableResourceCommand(this, plugin),
                new ListResourceCommand(this, plugin),
                new InfoResourceCommand(this, plugin),
                new TreeResourceCommand(this, plugin),
                new CheckResourceCommand(this, plugin),
                new CreateResourceCommand(this, plugin),
                new PackWorkflowCommand(this, plugin),
                new PackPreferencePlayerCommand(this, plugin),
                new PackPresetPlayerCommand(this, plugin),
                new PackPreferenceAdminCommand(this, plugin),
                new PackPresetAdminCommand(this, plugin),
                new SendResourcePackCommand(this, plugin),
                new SaveDefaultResourceCommand(this, plugin),
                new CleanCacheCommand(this, plugin),
                new DebugCustomModelDataCommand(this, plugin),
                new DebugItemModelCommand(this, plugin),
                new DebugItemModelObfuscationCommand(this, plugin),
                new DebugImageCommand(this, plugin),
                new PlaceFeatureCommand(this, plugin),
                new SpawnEntityCommand(this, plugin),
                new LootCommand(this, plugin),
                new ItemComponentCommand(this, plugin, ItemComponentCommand.Action.ADD),
                new ItemComponentCommand(this, plugin, ItemComponentCommand.Action.REMOVE),
                new ItemComponentCommand(this, plugin, ItemComponentCommand.Action.RESET),
                new MigrateWorldStorageCommand(this, plugin),
                new ClearWorldStorageCommand(this, plugin),
                new WorldSettingsCommand(this, plugin),
                new SetDamageVisibilityCommand(this, plugin)
        ));
    }
}
