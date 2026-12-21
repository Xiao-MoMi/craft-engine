package net.momirealms.craftengine.bukkit.plugin.command;

import net.kyori.adventure.util.Index;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.plugin.command.debug.*;
import net.momirealms.craftengine.bukkit.plugin.command.feature.*;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.plugin.command.AbstractCommandManager;
import net.momirealms.craftengine.core.plugin.command.CommandFeature;
import net.momirealms.craftengine.core.plugin.command.sender.Sender;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.incendo.cloud.SenderMapper;
import org.incendo.cloud.bukkit.CloudBukkitCapabilities;
import org.incendo.cloud.execution.ExecutionCoordinator;
import org.incendo.cloud.paper.LegacyPaperCommandManager;
import org.incendo.cloud.setting.ManagerSetting;

import java.util.List;
import java.util.Locale;

public final class BukkitCommandManager extends AbstractCommandManager<CommandSender> {
    private final BukkitCraftEngine plugin;
    private final Index<String, CommandFeature<CommandSender>> index;

    public BukkitCommandManager(BukkitCraftEngine plugin) {
        super(plugin, new LegacyPaperCommandManager<>(
                plugin.javaPlugin(),
                ExecutionCoordinator.simpleCoordinator(),
                SenderMapper.identity()
        ));
        this.plugin = plugin;
        this.index = Index.create(CommandFeature::getFeatureID, List.of(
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
        final LegacyPaperCommandManager<CommandSender> manager = (LegacyPaperCommandManager<CommandSender>) getCommandManager();
        manager.settings().set(ManagerSetting.ALLOW_UNSAFE_REGISTRATION, true);
        try {
            if (manager.hasCapability(CloudBukkitCapabilities.NATIVE_BRIGADIER)) {
                manager.registerBrigadier();
                manager.brigadierManager().setNativeNumberSuggestions(true);
            } else if (manager.hasCapability(CloudBukkitCapabilities.ASYNCHRONOUS_COMPLETION)) {
                manager.registerAsynchronousCompletions();
            }
        } catch (LinkageError e) {
            plugin.logger().warn("Failed to register Brigadier commands. This issue is caused by the cloud command library and requires an upstream fix.", e);
        }
    }

    @Override
    protected Locale getLocale(CommandSender sender) {
        if (sender instanceof Player player) {
            BukkitServerPlayer serverPlayer = BukkitAdaptor.adapt(player);
            if (serverPlayer == null) return null;
            return serverPlayer.selectedLocale();
        }
        return null;
    }

    @Override
    protected Sender wrapSender(CommandSender sender) {
        return this.plugin.senderFactory().wrap(sender);
    }

    @Override
    public Index<String, CommandFeature<CommandSender>> features() {
        return this.index;
    }
}
