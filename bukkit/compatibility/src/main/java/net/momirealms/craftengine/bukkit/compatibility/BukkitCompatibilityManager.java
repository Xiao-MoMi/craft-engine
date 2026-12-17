package net.momirealms.craftengine.bukkit.compatibility;

import cn.gtemc.itembridge.api.Provider;
import cn.gtemc.itembridge.core.BukkitItemBridge;
import cn.gtemc.levelerbridge.core.BukkitLevelerBridge;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.bukkit.block.entity.renderer.constant.BukkitBlockEntityElementConfigs;
import net.momirealms.craftengine.bukkit.compatibility.axiom.AxiomCraftEngineDisplay;
import net.momirealms.craftengine.bukkit.compatibility.bedrock.FloodgateUtils;
import net.momirealms.craftengine.bukkit.compatibility.bedrock.GeyserUtils;
import net.momirealms.craftengine.bukkit.compatibility.betterhud.BetterHudBridge;
import net.momirealms.craftengine.bukkit.compatibility.denizen.DenizenHook;
import net.momirealms.craftengine.bukkit.compatibility.entity.MythicMobsEntityProvider;
import net.momirealms.craftengine.bukkit.compatibility.fakeplayerplus.FakePlayerPlusHook;
import net.momirealms.craftengine.bukkit.compatibility.item.ItemBridgeSource;
import net.momirealms.craftengine.bukkit.compatibility.legacy.slimeworld.LegacySlimeFormatStorageAdaptor;
import net.momirealms.craftengine.bukkit.compatibility.leveler.LevelerBridgeLeveler;
import net.momirealms.craftengine.bukkit.compatibility.model.bettermodel.*;
import net.momirealms.craftengine.bukkit.compatibility.model.modelengine.*;
import net.momirealms.craftengine.bukkit.compatibility.mythicmobs.MythicItemDropListener;
import net.momirealms.craftengine.bukkit.compatibility.mythicmobs.MythicMechanicListener;
import net.momirealms.craftengine.bukkit.compatibility.mythicmobs.MythicMobsSkillFunction;
import net.momirealms.craftengine.bukkit.compatibility.mythicmobs.MythicMobsSpawnFunction;
import net.momirealms.craftengine.bukkit.compatibility.nameplates.CustomNameplateHatSettings;
import net.momirealms.craftengine.bukkit.compatibility.nameplates.CustomNameplateProviders;
import net.momirealms.craftengine.bukkit.compatibility.packetevents.WrappedBlockStateHelper;
import net.momirealms.craftengine.bukkit.compatibility.papi.PlaceholderAPIUtils;
import net.momirealms.craftengine.bukkit.compatibility.permission.LuckPermsEventListeners;
import net.momirealms.craftengine.bukkit.compatibility.permission.LuckPermsUtils;
import net.momirealms.craftengine.bukkit.compatibility.protection.CoreProtectProtectionLogger;
import net.momirealms.craftengine.bukkit.compatibility.quickshop.QuickShopItemExpressionHandler;
import net.momirealms.craftengine.bukkit.compatibility.skript.SkriptHook;
import net.momirealms.craftengine.bukkit.compatibility.slimeworld.SlimeFormatStorageAdaptor;
import net.momirealms.craftengine.bukkit.compatibility.vault.GiveMoneyFunction;
import net.momirealms.craftengine.bukkit.compatibility.vault.HasMoneyCondition;
import net.momirealms.craftengine.bukkit.compatibility.vault.TakeMoneyFunction;
import net.momirealms.craftengine.bukkit.compatibility.vault.VaultUtils;
import net.momirealms.craftengine.bukkit.compatibility.viaversion.ViaVersionUtils;
import net.momirealms.craftengine.bukkit.compatibility.worldedit.WorldEditBlockRegister;
import net.momirealms.craftengine.bukkit.compatibility.worldguard.WorldGuardRegionCondition;
import net.momirealms.craftengine.bukkit.entity.furniture.element.BukkitFurnitureElementConfigs;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.world.BukkitWorldManager;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.entity.furniture.ExternalModel;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.network.ClientboundItemRewriter;
import net.momirealms.craftengine.core.pack.bedrock.hud.BetterHudPack;
import net.momirealms.craftengine.core.plugin.compatibility.*;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.context.CommonConditions;
import net.momirealms.craftengine.core.plugin.context.CommonFunctions;
import net.momirealms.craftengine.core.plugin.context.condition.AlwaysFalseCondition;
import net.momirealms.craftengine.core.plugin.context.function.DummyFunction;
import net.momirealms.craftengine.core.plugin.locale.TranslationManager;
import net.momirealms.craftengine.core.plugin.network.NetWorkUser;
import net.momirealms.craftengine.core.util.*;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.sparrow.message.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.Nullable;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.NoSuchFileException;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

@SuppressWarnings("unused")
public final class BukkitCompatibilityManager implements CompatibilityManager {
    private final BukkitCraftEngine plugin;
    private volatile BetterHudBridge betterHudBridge;
    private final Map<String, ModelProvider> modelProviders;
    private final Map<String, TagResolverProvider> tagResolverProviders;
    private final Map<String, ItemSource> itemSources;
    private final Map<String, LevelerProvider> levelerProviders;
    private final Map<String, EntityProvider> entityProviders;
    private final Map<String, ProtectionLogger> protectionLoggers;
    private final Set<String> loggedPlugins;
    private ModelProvider[] modelProviderArray;
    private TagResolverProvider[] tagResolverProviderArray = null;
    private ProtectionLogger[] protectionLoggerArray;
    private AxiomCraftEngineDisplay axiomCraftEngineDisplay;
    private JsonObject blueMapBlockColors = new JsonObject();
    private boolean hasPlaceholderAPI;
    private boolean hasGeyser;
    private boolean hasFloodgate;
    private boolean hasLuckPerms;
    private boolean hasViaVersion;

    public BukkitCompatibilityManager(BukkitCraftEngine plugin) {
        this.plugin = plugin;
        this.itemSources = new HashMap<>();
        this.levelerProviders = new HashMap<>();
        this.entityProviders = new HashMap<>();
        this.protectionLoggers = new HashMap<>();
        this.modelProviders = new HashMap<>();
        this.tagResolverProviders = new HashMap<>();
        this.loggedPlugins = new HashSet<>();
        this.modelProviderArray = new ModelProvider[0];
        this.protectionLoggerArray = new ProtectionLogger[0];
    }

    @Override
    public int remapEntityId(int entityId) {
        if (this.modelProviderArray.length > 0) {
            for (int i = 0; i < this.modelProviderArray.length; i++) {
                entityId = this.modelProviderArray[i].remapEntityId(entityId);
            }
        }
        return entityId;
    }

    @Override
    public ModelProvider getModelProvider(final String id) {
        return this.modelProviders.get(id);
    }

    @Override
    public void registerModelProvider(final ModelProvider provider) {
        this.modelProviders.put(provider.plugin(), provider);
        this.modelProviderArray = this.modelProviders.values().toArray(new ModelProvider[0]);
    }

    @Override
    public ItemSource getItemSource(String id) {
        return this.itemSources.get(id);
    }

    @Override
    public List<ItemSource> itemSources() {
        return this.itemSources.values().stream()
                .sorted(Comparator.comparing(ItemSource::plugin))
                .toList();
    }

    @Override
    public void registerItemSource(ItemSource itemSource) {
        this.itemSources.put(itemSource.plugin(), itemSource);
    }

    @Override
    public LevelerProvider getLevelerProvider(String id) {
        return this.levelerProviders.get(id);
    }

    @Override
    public void registerLevelerProvider(LevelerProvider provider) {
        this.levelerProviders.put(provider.plugin(), provider);
    }

    @Override
    public EntityProvider getEntityProvider(String id) {
        return this.entityProviders.get(id);
    }

    @Override
    public void registerEntityProvider(EntityProvider provider) {
        this.entityProviders.put(provider.plugin(), provider);
    }

    @Override
    public void registerProtectionLogger(ProtectionLogger logger) {
        this.protectionLoggers.put(logger.plugin(), logger);
        this.protectionLoggerArray = this.protectionLoggers.values().toArray(new ProtectionLogger[0]);
    }

    @Override
    public void logSingleSlotContainerTransaction(Player player,
                                                  WorldPosition position,
                                                  @Nullable Item oldItem,
                                                  @Nullable Item newItem) {
        for (ProtectionLogger logger : this.protectionLoggerArray) {
            try {
                logger.logContainerTransaction(player, position, oldItem, newItem);
            } catch (Throwable e) {
                this.plugin.logger().warn("Failed to log container transaction with " + logger.plugin(), e);
            }
        }
    }

    @Override
    public void logItemFrameTransaction(Player player,
                                        WorldPosition position,
                                        Direction direction,
                                        @Nullable Item oldItem,
                                        @Nullable Item newItem) {
        for (ProtectionLogger logger : this.protectionLoggerArray) {
            try {
                logger.logItemFrameTransaction(player, position, direction, oldItem, newItem);
            } catch (Throwable e) {
                this.plugin.logger().warn("Failed to log item frame transaction with " + logger.plugin(), e);
            }
        }
    }

    @Override
    public void onEnable() {
        this.initSlimeWorldHook();
        // BetterHud 关闭资源合并时会在 ServerLoadEvent 内完成首次加载，延迟任务执行时可能已错过结果。
        if (Config.bedrockBetterHudEnabled() && this.hasPlugin("BetterHud")) {
            this.registerBetterHud();
        }
        // WorldEdit
        // FastAsyncWorldEdit
        if (this.isPluginEnabled("FastAsyncWorldEdit")) {
            runCatchingHook(this::initFastAsyncWorldEditHook, "FastAsyncWorldEdit");
        } else if (this.isPluginEnabled("WorldEdit")) {
            runCatchingHook(() -> WorldEditBlockRegister.init(false), "WorldEdit");
        }
        if (this.hasPlugin("BetterModel")) {
            runCatchingHook(() -> {
                BukkitBlockEntityElementConfigs.register(Key.ce("better_model"), new BetterModelBlockEntityElementConfig.Factory());
                BukkitFurnitureElementConfigs.register(Key.ce("better_model"), BetterModelFurnitureElementConfig.FACTORY);
                registerModelProvider(new BetterModelProvider());
                Bukkit.getPluginManager().registerEvents(new BetterModelItemModels(Bukkit.getPluginManager().getPlugin("BetterModel")), this.plugin.javaPlugin());
                new BetterModelNativeBridge(this.plugin, Bukkit.getPluginManager().getPlugin("BetterModel")).start();
            }, "BetterModel");
        }
        if (this.hasPlugin("ModelEngine")) {
            runCatchingHook(() -> {
                BukkitBlockEntityElementConfigs.register(Key.ce("model_engine"), new ModelEngineBlockEntityElementConfig.Factory());
                BukkitFurnitureElementConfigs.register(Key.ce("model_engine"), ModelEngineFurnitureElementConfig.FACTORY);
                registerModelProvider(new ModelEngineProvider());
                Bukkit.getPluginManager().registerEvents(new ModelEngineItemModels(Bukkit.getPluginManager().getPlugin("ModelEngine")), this.plugin.javaPlugin());
                new ModelEngineNativeBridge(this.plugin, Bukkit.getPluginManager().getPlugin("ModelEngine")).start();
            }, "ModelEngine");
        }
        if (this.hasPlugin("CustomNameplates")) {
            runCatchingHook(() -> {
                registerTagResolverProvider(new CustomNameplateProviders.Background());
                registerTagResolverProvider(new CustomNameplateProviders.Nameplate());
                registerTagResolverProvider(new CustomNameplateProviders.Bubble());
                new CustomNameplateHatSettings().register();
            }, "CustomNameplates");
        }
        Key worldGuardRegion = Key.of("worldguard:region");
        if (this.hasPlugin("WorldGuard")) {
            runCatchingHook(() -> CommonConditions.register(worldGuardRegion, WorldGuardRegionCondition.factory()), "WorldGuard");
        } else {
            CommonConditions.register(worldGuardRegion, AlwaysFalseCondition.factory());
        }
        if (this.hasPlugin("Geyser-Spigot")) {
            this.hasGeyser = true;
        }
        if (this.hasPlugin("floodgate")) {
            this.hasFloodgate = true;
        }
        if (this.hasPlugin("MythicMobs")) {
            runCatchingHook(() -> new MythicMechanicListener(this.plugin), "MythicMobs");
        }
        // 对安装了 FreedomChat 的用户告警
        if (Bukkit.getPluginManager().getPlugin("FreedomChat") != null) {
            this.plugin.logger().error("");
            if (Locale.getDefault() == Locale.SIMPLIFIED_CHINESE) {
                this.plugin.logger().error("CraftEngine 与 FreedomChat 不兼容，请立即卸载 FreedomChat");
                this.plugin.logger().error("作为替代方案，请在 config.yml 中启用 disable-chat-report 选项");
            } else {
                this.plugin.logger().error("CraftEngine is incompatible with FreedomChat. Please uninstall FreedomChat immediately.");
                this.plugin.logger().error("As an alternative, enable disable-chat-report in config.yml.");
            }
            this.plugin.logger().error("");
        }
    }

    @Override
    public void onInitialResourcesLoaded() {
        // 初始资源加载完成后（早于 Denizen 首个 tick 的脚本解析），登记命名空间供事件匹配器使用
        if (this.isPluginEnabled("Denizen")) {
            try {
                DenizenHook.registerNamespacesAsNotSwitches();
            } catch (Throwable e) {
                this.plugin.logger().warn("Failed to register CraftEngine namespaces to Denizen", e);
            }
        }
    }

    @Override
    public void onDelayedEnable() {
        this.hasViaVersion = this.isPluginEnabled("ViaVersion");
        if (this.isPluginEnabled("CoreProtect")) {
            runCatchingHook(() -> registerProtectionLogger(new CoreProtectProtectionLogger()), "CoreProtect");
        }
        if (this.isPluginEnabled("PlaceholderAPI")) {
            runCatchingHook(() -> {
                PlaceholderAPIUtils.registerExpansions(this.plugin);
                this.hasPlaceholderAPI = true;
            }, "PlaceholderAPI");
        }
        if (this.isPluginEnabled("LuckPerms")) {
            runCatchingHook(this::initLuckPermsHook, "LuckPerms");
        }
        if (this.isPluginEnabled("Skript")) {
            runCatchingHook(SkriptHook::register, "Skript");
        }
        if (this.isPluginEnabled("Vault")) {
            runCatchingHook(() -> {
                VaultUtils.init();
                if (VaultUtils.hasEconomy()) {
                    CommonConditions.register(Key.ce("has_money"), HasMoneyCondition.factory());
                    CommonFunctions.register(Key.ce("take_money"), TakeMoneyFunction.factory(CommonConditions::fromConfig));
                    CommonFunctions.register(Key.ce("give_money"), GiveMoneyFunction.factory(CommonConditions::fromConfig));
                } else {
                    registerVaultFallbacks();
                }
            }, "Vault");
        } else {
            registerVaultFallbacks();
        }
        // 必须在 onDelayedEnable 注册：CraftEngine 是 paper 插件，先于 legacy 插件 Denizen 完成 enable，
        // 此时尚无法检测到 Denizen；而本方法在首个 tick 执行（Denizen 已 enable），
        // 且本任务的排队早于 Denizen 同 tick 的脚本解析任务，事件索引构建前注册完成
        if (this.isPluginEnabled("Denizen")) {
            runCatchingHook(DenizenHook::register, "Denizen");
        }
        if (this.isPluginEnabled("MythicMobs")) {
            runCatchingHook(() -> {
                new MythicItemDropListener(this.plugin);
                this.registerEntityProvider(new MythicMobsEntityProvider());
                CommonFunctions.register(Key.ce("mythic_mobs_skill"), MythicMobsSkillFunction.factory(CommonConditions::fromConfig));
                CommonFunctions.register(Key.ce("cast_mythic_skill"), MythicMobsSkillFunction.factory(CommonConditions::fromConfig));
                CommonFunctions.register(Key.ce("spawn_mythic_mob"), MythicMobsSpawnFunction.factory(CommonConditions::fromConfig));
            }, "MythicMobs");
        }
        if (this.isPluginEnabled("QuickShop-Hikari")) {
            runCatchingHook(() -> new QuickShopItemExpressionHandler(this.plugin).register(), "QuickShop-Hikari");
        }
        if (this.isPluginEnabled("packetevents") && Config.injectPacketEvents()) {
            runCatchingHook(() -> WrappedBlockStateHelper.register(null), "packetevents");
        }
        if (this.isPluginEnabled("GrimAC") && Config.injectPacketEvents()) {
            try {
                if (WrappedBlockStateHelper.registerGrim()) {
                    logHook("GrimAC");
                }
            } catch (Throwable e) {
                this.plugin.logger().warn("Failed to hook GrimAC", e);
            }
        }
        BukkitLevelerBridge levelerBridge = BukkitLevelerBridge.builder()
                .detectSupportedPlugins(
                        this::logHook,
                        (s, t) -> this.plugin.logger().warn("Failed to hook " + s, t),
                        null
                )
                .build();
        for (cn.gtemc.levelerbridge.api.LevelerProvider<org.bukkit.entity.Player> provider : levelerBridge.providers()) {
            this.registerLevelerProvider(new LevelerBridgeLeveler(provider));
        }
        BukkitItemBridge itemBridge = BukkitItemBridge.builder()
                .detectSupportedPlugins(
                        this::logHook,
                        (s, t) -> this.plugin.logger().warn("Failed to hook " + s, t),
                        p -> !p.getName().equalsIgnoreCase("CraftEngine")
                )
                .build();
        for (Provider<ItemStack, org.bukkit.entity.Player> provider : itemBridge.providers()) {
            this.registerItemSource(new ItemBridgeSource(provider));
        }
        if (this.isPluginEnabled("BlueMap")) {
            runCatchingHook(this::initBlueMapHook, "BlueMap");
        }
        if (Config.hookAxiomPaper() && this.isPluginEnabled("AxiomPaper")) {
            runCatchingHook(() -> axiomCraftEngineDisplay = new AxiomCraftEngineDisplay(this.plugin), "AxiomPaper");
        }
        if (this.isPluginEnabled("FakePlayerPlus")) {
            runCatchingHook(() -> FakePlayerPlusHook.register(this.plugin), "FakePlayerPlus");
        }
        this.loggedPlugins.clear();
    }

    @Override
    public void runDelayedSyncTasks() {
        BetterHudBridge bridge = this.betterHudBridge;
        if (bridge == null && Config.bedrockBetterHudEnabled()) {
            if (this.isPluginEnabled("BetterHud")) {
                this.registerBetterHud();
                bridge = this.betterHudBridge;
            } else {
                this.plugin.logger().warn("Bedrock BetterHud integration is enabled but BetterHud is unavailable");
            }
        }
        if (bridge != null) {
            bridge.reload();
        }
        if (axiomCraftEngineDisplay != null) {
            axiomCraftEngineDisplay.registerAllItems();
        }
    }

    private void registerBetterHud() {
        this.runCatchingHook(() -> {
            this.betterHudBridge = new BetterHudBridge(this.plugin, this.getPlugin("BetterHud"), this::detachBetterHud);
        }, "BetterHud");
    }

    private void detachBetterHud(BetterHudBridge bridge) {
        if (this.betterHudBridge == bridge) {
            this.betterHudBridge = null;
        }
    }

    @Nullable
    @Override
    public BetterHudProvider betterHud() {
        BetterHudBridge bridge = this.betterHudBridge;
        return bridge == null ? null : bridge.provider();
    }

    @Override
    public BetterHudPack.Assets betterHudAssets() {
        BetterHudBridge bridge = this.betterHudBridge;
        return bridge == null ? BetterHudPack.Assets.EMPTY : bridge.assets();
    }

    private void runCatchingHook(ThrowableRunnable runnable, String plugin) {
        try {
            runnable.run();
            logHook(plugin);
        } catch (Throwable e) {
            this.plugin.logger().warn("Failed to hook " + plugin, e);
        }
    }

    private interface ThrowableRunnable {
        void run() throws Throwable;
    }

    @Override
    public void registerTagResolverProvider(TagResolverProvider provider) {
        this.tagResolverProviders.put(provider.name(), provider);
        this.tagResolverProviderArray = this.tagResolverProviders.values().toArray(new TagResolverProvider[0]);
        AdventureHelper.refreshExternalTagResolvers();
    }

    private void logHook(String plugin) {
        if (!this.loggedPlugins.add(plugin)) return;
        TranslationManager.info("plugin.compatibility", plugin);
    }

    @Override
    public ExternalModel createModel(String id) {
        for (ModelProvider modelProvider : this.modelProviders.values()) {
            ExternalModel model = modelProvider.createModel(id);
            if (model != null) {
                return model;
            }
        }
        return null;
    }

    private void initLuckPermsHook() {
        new LuckPermsEventListeners(this.plugin.javaPlugin(), this.plugin.fontManager()::refreshEmojiSuggestions);
        this.hasLuckPerms = true;
    }

    private void registerVaultFallbacks() {
        CommonConditions.register(Key.ce("has_money"), AlwaysFalseCondition.factory());
        CommonFunctions.register(Key.ce("take_money"), section -> DummyFunction.INSTANCE);
        CommonFunctions.register(Key.ce("give_money"), section -> DummyFunction.INSTANCE);
    }

    private void initSlimeWorldHook() {
        BukkitWorldManager worldManager = this.plugin.worldManager();
        if (VersionHelper.isOrAbove1_21_4) {
            try {
                Class.forName("com.infernalsuite.asp.api.AdvancedSlimePaperAPI");
                runCatchingHook(() -> {
                    SlimeFormatStorageAdaptor adaptor = new SlimeFormatStorageAdaptor(worldManager);
                    worldManager.setStorageAdaptor(adaptor);
                    Bukkit.getPluginManager().registerEvents(adaptor, this.plugin.javaPlugin());
                }, "AdvancedSlimePaper");
            } catch (ClassNotFoundException ignored) {
            }
        } else {
            try {
                Class.forName("com.infernalsuite.aswm.api.SlimePlugin");
                runCatchingHook(() -> {
                    LegacySlimeFormatStorageAdaptor adaptor = new LegacySlimeFormatStorageAdaptor(worldManager, 1);
                    worldManager.setStorageAdaptor(adaptor);
                    Bukkit.getPluginManager().registerEvents(adaptor, this.plugin.javaPlugin());
                }, "AdvancedSlimePaper");
            } catch (ClassNotFoundException ignored) {
                if (hasPlugin("SlimeWorldPlugin")) {
                    runCatchingHook(() -> {
                        LegacySlimeFormatStorageAdaptor adaptor = new LegacySlimeFormatStorageAdaptor(worldManager, 2);
                        worldManager.setStorageAdaptor(adaptor);
                        Bukkit.getPluginManager().registerEvents(adaptor, this.plugin.javaPlugin());
                    }, "AdvancedSlimePaper");
                }
            }
        }
    }

    @SuppressWarnings({"deprecation", "DataFlowIssue"})
    private void initFastAsyncWorldEditHook() {
        Plugin fastAsyncWorldEdit = Bukkit.getPluginManager().getPlugin("FastAsyncWorldEdit");
        String version = VersionHelper.hasPaperPatch ? fastAsyncWorldEdit.getPluginMeta().getVersion() : fastAsyncWorldEdit.getDescription().getVersion();
        if (VersionHelper.isOrAbove1_20_3 && !WorldEditBlockRegister.checkFAWECompatible(version)) {
            this.plugin.logger().error("");
            if (Locale.SIMPLIFIED_CHINESE.equals(Locale.getDefault())) {
                this.plugin.logger().error("[兼容性] 插件需要更新 FastAsyncWorldEdit 到 2.13.0 或更高版本，以获得更好的兼容性 (当前版本: " + version + ")");
                this.plugin.logger().error("[兼容性] 请前往 https://ci.athion.net/job/FastAsyncWorldEdit/ 下载最新版本");
            } else {
                this.plugin.logger().error("[Compatibility] Update FastAsyncWorldEdit to v2.13.0+ for better compatibility (Current: " + version + ")");
                this.plugin.logger().error("[Compatibility] Download latest version: https://ci.athion.net/job/FastAsyncWorldEdit/");
            }
            this.plugin.logger().error("");
        }
        WorldEditBlockRegister.init(true);
    }

    private void initBlueMapHook() throws Throwable {
        Plugin blueMap = Objects.requireNonNull(Bukkit.getPluginManager().getPlugin("BlueMap"));
        try (InputStream is = blueMap.getResource("de/bluecolored/bluemap/resourceExtensions.zip")) {
            Objects.requireNonNull(is, "de/bluecolored/bluemap/resourceExtensions.zip");
            try (ZipInputStream zis = new ZipInputStream(is)) {
                ZipEntry entry;
                while ((entry = zis.getNextEntry()) != null) {
                    if (!"assets/minecraft/blockColors.json".equals(entry.getName())) continue;
                    this.blueMapBlockColors = GsonHelper.parseJsonToJsonObject(new String(zis.readAllBytes(), StandardCharsets.UTF_8));
                    return;
                }
            }
        }
        throw new NoSuchFileException("de/bluecolored/bluemap/resourceExtensions.zip/assets/minecraft/blockColors.json");
    }

    private Plugin getPlugin(String name) {
        return Bukkit.getPluginManager().getPlugin(name);
    }

    @Override
    public boolean hasPlaceholderAPI() {
        return this.hasPlaceholderAPI;
    }

    @Override
    public boolean isPluginEnabled(String plugin) {
        return Bukkit.getPluginManager().isPluginEnabled(plugin);
    }

    @Override
    public boolean hasPlugin(String plugin) {
        return Bukkit.getPluginManager().getPlugin(plugin) != null;
    }

    @Override
    public String parse(Player player, String text) {
        return player == null
                ? PlaceholderAPIUtils.parse(null, text)
                : PlaceholderAPIUtils.parse((org.bukkit.entity.Player) player.platformPlayer(), text);
    }

    @Override
    public String parse(Player player1, Player player2, String text) {
        return PlaceholderAPIUtils.parse((org.bukkit.entity.Player) player1.platformPlayer(), (org.bukkit.entity.Player) player2.platformPlayer(), text);
    }

    @Override
    public int getViaVersionProtocolVersion(NetWorkUser user) {
        return ViaVersionUtils.getPlayerProtocolVersion(user);
    }

    @Override
    @Nullable
    public ClientboundItemRewriter getViaVersionClientboundItemRewriter(NetWorkUser user, int serverProtocol, int clientProtocol) {
        return this.hasViaVersion ? ViaVersionUtils.getClientboundItemRewriter(user, serverProtocol, clientProtocol) : null;
    }

    @Override
    public TagResolver[] createExternalTagResolvers() {
        if (this.tagResolverProviderArray == null) return null;
        int length = this.tagResolverProviderArray.length;
        TagResolver[] resolvers = new TagResolver[length];
        for (int i = 0; i < length; i++) {
            resolvers[i] = this.tagResolverProviderArray[i].getTagResolver();
        }
        return resolvers;
    }

    @Override
    public boolean isBedrockPlayer(Player player) {
        UUID uuid = player.uuid();
        if (this.hasFloodgate && FloodgateUtils.isFloodgatePlayer(uuid)) {
            return true;
        }
        if (this.hasGeyser && GeyserUtils.isGeyserPlayer(uuid)) {
            return true;
        }
        String namePrefix = Config.bedrockIdentificationNamePrefix();
        if (!namePrefix.isEmpty() && player.name().startsWith(namePrefix)) {
            return true;
        }
        return Config.identifyBedrockByFloodgateUuid() && uuid.getMostSignificantBits() == 0;
    }

    @Override
    public boolean hasPermission(NetWorkUser user, String permission) {
        if (((Player) user).platformPlayer() instanceof org.bukkit.entity.Player player) {
            return player.hasPermission(permission);
        }
        if (this.hasLuckPerms) {
            return LuckPermsUtils.hasPermission(user, permission);
        }
        return false;
    }

    @Override
    public void blueMapBlockColors(ImmutableBlockState state, BiConsumer<String, JsonElement> callback) {
        if (this.blueMapBlockColors.asMap().isEmpty() || state == null || state.isEmpty()) return;
        String visualId = state.visualBlockState().ownerId().asString();
        JsonElement value = this.blueMapBlockColors.get(visualId);
        if (value == null) return;
        callback.accept(BlockStateUtils.getBlockOwnerIdFromState(state.customBlockState().minecraftState()).asString(), value);
    }
}
