package net.momirealms.craftengine.bukkit.plugin.user;

import ca.spottedleaf.concurrentutil.map.concurrent.ints.ConcurrentChainedInt2ObjectHashTable;
import ca.spottedleaf.concurrentutil.map.concurrent.longs.ConcurrentChainedLong2ReferenceHashTable;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.google.common.collect.Lists;
import com.mojang.authlib.properties.PropertyMap;
import io.netty.buffer.Unpooled;
import io.netty.channel.*;
import io.netty.util.ReferenceCountUtil;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bedrock.network.BedrockProtocol.BetterHudCapability;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture;
import net.momirealms.craftengine.bukkit.block.entity.SignEditor;
import net.momirealms.craftengine.bukkit.block.entity.renderer.display.BukkitDestroyStageDisplayRecorder;
import net.momirealms.craftengine.bukkit.entity.BukkitLivingEntity;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import net.momirealms.craftengine.bukkit.item.BukkitItem;
import net.momirealms.craftengine.bukkit.item.BukkitItemManager;
import net.momirealms.craftengine.bukkit.item.recipe.BukkitRecipeManager;
import net.momirealms.craftengine.bukkit.pack.ResourcePackConfigurationTask;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.plugin.gui.CraftEngineGUIHolder;
import net.momirealms.craftengine.bukkit.plugin.network.BukkitNetworkManager;
import net.momirealms.craftengine.bukkit.plugin.network.EquipmentLodTracker;
import net.momirealms.craftengine.bukkit.plugin.network.handler.SelfPlayerPacketHandler;
import net.momirealms.craftengine.bukkit.plugin.ui.BukkitUiWindow;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.bukkit.util.ResourcePackUtils;
import net.momirealms.craftengine.bukkit.world.BukkitContainer;
import net.momirealms.craftengine.bukkit.world.DelegatingContainer;
import net.momirealms.craftengine.bukkit.world.WorldlyContainerHolder;
import net.momirealms.craftengine.core.advancement.AdvancementType;
import net.momirealms.craftengine.core.attribute.damage.DamageVisibility;
import net.momirealms.craftengine.core.block.BlockStateWrapper;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.render.ConstantBlockEntityRenderer;
import net.momirealms.craftengine.core.block.entity.render.DynamicBlockEntityRenderer;
import net.momirealms.craftengine.core.block.entity.render.display.DestroyStageDisplayEntity;
import net.momirealms.craftengine.core.block.entity.render.display.DestroyStageDisplayEntitySetting;
import net.momirealms.craftengine.core.block.entity.render.display.DestroyStageDisplayRecorder;
import net.momirealms.craftengine.core.entity.culling.Cullable;
import net.momirealms.craftengine.core.entity.culling.CullableHolder;
import net.momirealms.craftengine.core.entity.culling.CullingData;
import net.momirealms.craftengine.core.entity.culling.EntityCulling;
import net.momirealms.craftengine.core.entity.furniture.FurnitureVariant;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureLightData;
import net.momirealms.craftengine.core.entity.furniture.hitbox.FurnitureHitBoxConfig;
import net.momirealms.craftengine.core.entity.furniture.setting.FurnitureHitData;
import net.momirealms.craftengine.core.entity.player.GameMode;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.pack.bedrock.hud.BetterHudSession;
import net.momirealms.craftengine.core.pack.host.ResourcePackDownloadData;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.compatibility.BetterHudProvider;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.context.CooldownData;
import net.momirealms.craftengine.core.plugin.context.PlayerContext;
import net.momirealms.craftengine.core.plugin.context.PlayerOptionalContext;
import net.momirealms.craftengine.core.plugin.dialog.Dialog;
import net.momirealms.craftengine.core.plugin.dialog.internal.DialogSession;
import net.momirealms.craftengine.core.plugin.locale.TranslationManager;
import net.momirealms.craftengine.core.plugin.network.ConnectionState;
import net.momirealms.craftengine.core.plugin.network.EntityPacketHandler;
import net.momirealms.craftengine.core.plugin.network.ProtocolVersion;
import net.momirealms.craftengine.core.plugin.network.mod.ClientCustomPacket;
import net.momirealms.craftengine.core.plugin.network.mod.ClientCustomPacketType;
import net.momirealms.craftengine.core.plugin.network.mod.protocol.ClientboundBedrockHandshakePacket;
import net.momirealms.craftengine.core.plugin.network.mod.protocol.ClientboundBetterHudPacket;
import net.momirealms.craftengine.core.plugin.network.mod.protocol.ClientboundCreativeModeTabItemsPacket;
import net.momirealms.craftengine.core.registry.BuiltInRegistries;
import net.momirealms.craftengine.core.sound.SoundData;
import net.momirealms.craftengine.core.sound.SoundSource;
import net.momirealms.craftengine.core.util.*;
import net.momirealms.craftengine.core.util.random.RandomUtils;
import net.momirealms.craftengine.core.world.*;
import net.momirealms.craftengine.core.world.chunk.client.ClientChunk;
import net.momirealms.craftengine.core.world.collision.AABB;
import net.momirealms.craftengine.core.world.particle.ParticleConfig;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.CraftWorldProxy;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import net.momirealms.craftengine.proxy.minecraft.core.HolderProxy;
import net.momirealms.craftengine.proxy.minecraft.core.particles.ParticleOptionsProxy;
import net.momirealms.craftengine.proxy.minecraft.network.ConnectionProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.common.ClientboundClearDialogPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.common.ClientboundResourcePackPopPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.*;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.login.ClientboundLoginDisconnectPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.server.MinecraftServerProxy;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerLevelProxy;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerPlayerGameModeProxy;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerPlayerProxy;
import net.momirealms.craftengine.proxy.minecraft.server.network.ServerCommonPacketListenerImplProxy;
import net.momirealms.craftengine.proxy.minecraft.server.network.ServerConfigurationPacketListenerImplProxy;
import net.momirealms.craftengine.proxy.minecraft.server.network.ServerGamePacketListenerImplProxy;
import net.momirealms.craftengine.proxy.minecraft.server.network.config.JoinWorldTaskProxy;
import net.momirealms.craftengine.proxy.minecraft.server.network.config.ServerResourcePackConfigurationTaskProxy;
import net.momirealms.craftengine.proxy.minecraft.sounds.SoundSourceProxy;
import net.momirealms.craftengine.proxy.minecraft.stats.RecipeBookProxy;
import net.momirealms.craftengine.proxy.minecraft.stats.ServerRecipeBookProxy;
import net.momirealms.craftengine.proxy.minecraft.util.thread.BlockableEventLoopProxy;
import net.momirealms.craftengine.proxy.minecraft.world.InteractionHandProxy;
import net.momirealms.craftengine.proxy.minecraft.world.effect.MobEffectsProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityTypesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.LivingEntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.ai.attributes.AttributeInstanceProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.ai.attributes.AttributesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.player.AbilitiesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.player.PlayerProxy;
import net.momirealms.craftengine.proxy.minecraft.world.inventory.AbstractContainerMenuProxy;
import net.momirealms.craftengine.proxy.minecraft.world.inventory.InventoryMenuProxy;
import net.momirealms.craftengine.proxy.minecraft.world.inventory.SlotProxy;
import net.momirealms.craftengine.proxy.minecraft.world.item.ItemCooldownsProxy;
import net.momirealms.craftengine.proxy.minecraft.world.item.component.SwingAnimationProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockAndLightGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.ClipContextProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.chunk.ChunkSourceProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.BlockHitResultProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.Vec3Proxy;
import net.momirealms.craftengine.proxy.paper.chunk.system.entity.RegionizedPlayerChunkLoaderProxy;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

public class BukkitServerPlayer extends BukkitLivingEntity implements Player {
    public static final NamespacedKey SELECTED_LOCALE_KEY = KeyUtils.toNamespacedKey(Key.ce("locale"));
    public static final NamespacedKey ENTITY_CULLING_DISTANCE_SCALE = KeyUtils.toNamespacedKey(Key.ce("entity_culling_distance_scale"));
    public static final NamespacedKey DISPLAY_ENTITY_VIEW_DISTANCE_SCALE = KeyUtils.toNamespacedKey(Key.ce("display_entity_view_distance_scale"));
    public static final NamespacedKey ENABLE_ENTITY_CULLING = KeyUtils.toNamespacedKey(Key.ce("enable_entity_culling"));
    public static final NamespacedKey ENABLE_FURNITURE_DEBUG = KeyUtils.toNamespacedKey(Key.ce("enable_furniture_debug"));
    public static final NamespacedKey DAMAGE_VISIBILITY = KeyUtils.toNamespacedKey(Key.ce("damage_visibility"));
    public static final NamespacedKey ITEM_MODEL_OBFUSCATION = KeyUtils.toNamespacedKey(Key.ce("item_model_obfuscation"));
    private static final int HIT_BLOCK_INTERVAL = 4;
    private final BukkitCraftEngine plugin;

    // connection state
    private final Channel channel;
    private final Set<UUID> resourcePackUUID = Collections.synchronizedSet(new HashSet<>(4));
    private final EntityCulling culling;
    private ChannelHandler connection;
    private InetAddress address;
    private String name;
    private UUID uuid;
    private int entityId;
    private PropertyMap propertyMap;
    private boolean isNameVerified;
    private boolean isUUIDVerified;
    private ConnectionState decoderState = ConnectionState.HANDSHAKING; // inbound(decode|c2s)
    private ConnectionState encoderState = ConnectionState.HANDSHAKING; // outbound(encode|s2c)
    private boolean shouldProcessFinishConfiguration = true;
    private boolean recipeBookResendPending;
    // some references
    private org.bukkit.entity.Player bukkitPlayer;
    private Object nmsPlayer;
    // client side dimension info
    private World clientSideWorld;    // check main hand/offhand interaction
    private int lastSuccessfulInteraction;
    // to prevent duplicated events
    private int lastInteractEntityWithMainHand;
    private int lastInteractEntityWithOffHand;
    // re-sync attribute timely to prevent some bugs
    private long lastAttributeSyncTime;
    // for breaking blocks
    private int lastSentState = -1;
    private int lastHitBlockTime;
    private BlockPos destroyPos;
    private Object destroyedState;
    private boolean isDestroyingBlock;
    private volatile boolean miningTargetPending = true;
    private long lastMiningTargetCheck = Integer.MIN_VALUE;
    private boolean serverControlledMining;
    private boolean awaitingVanillaMiningStart;
    // client-side ItemDisplay used to visualize custom-block destroy progress when the
    // block has a destroy_stages setting; null when no such display is active
    private DestroyStageDisplayRecorder.Entry destroyStageEntry;
    private boolean swingHandAck;
    private int lastSwingHandTick;
    private float miningProgress;
    // for client visual sync
    private int resentSoundTick;
    private int resentSwingTick;
    // has fabric client mod or not
    private boolean enableClientCustomBlock = false;
    private int clientModProtocol = -1;
    private int bedrockProtocol = -1;
    private boolean hasBedrockExtension;
    private BetterHudCapability betterHudCapability = BetterHudCapability.UNAVAILABLE;
    private int betterHudTicks;
    private BetterHudSession betterHud;
    private IntIdentityList blockList = new IntIdentityList(BlockStateUtils.vanillaBlockStateCount());
    private IntIdentityList biomeList;
    private boolean needsBlockStateBitWidthConversion = MiscUtils.ceilLog2(this.blockList.size()) != MiscUtils.ceilLog2(RegistryUtils.currentBlockRegistrySize());
    // cache if player can break blocks
    private boolean clientSideCanBreak = true;
    // 血量缩放：最近一次 UpdateAttributes 包内算出的客户端可见血量上限，-1 表示未知
    private double clientSideMaxHealth = 20;
    // a cooldown for better breaking experience
    private int lastSuccessfulBreak;
    // player's game tick
    private int gameTicks;
    // Captured before NMS resets attackStrengthTicker. One primary attack may
    // synchronously produce several player_attack damage events through sweeping
    private int capturedAttackStrengthTick = Integer.MIN_VALUE;
    private float capturedAttackStrength;
    // cache interaction range here
    private int lastUpdateInteractionRangeTick = -20;
    private double cachedInteractionRange;
    // cooldown data
    private CooldownData cooldownData;
    // tracked chunks
    private ConcurrentChainedLong2ReferenceHashTable<ClientChunk> trackedChunks;
    // entity view
    private ConcurrentChainedInt2ObjectHashTable<EntityPacketHandler> entityTypeView;
    private EquipmentLodTracker equipmentLod;
    // 通过指令或api设定的语言
    @Nullable
    private Locale selectedLocale;
    // 客户端选择的语言
    private Locale clientLocale;
    // 跟踪到的方块实体渲染器
    private Map<BlockPos, CullableHolder> trackedBlockEntityRenderers;
    private Map<BlockPos, CullableHolder> trackedDynamicBlockEntityRenderers;
    private Map<Integer, CullableHolder> trackedEntities;
    private Vec3d firstPersonCameraVec3;
    private Vec3d thirdPersonCameraVec3;
    // 是否启用实体剔除
    private boolean enableEntityCulling;
    private boolean itemModelObfuscationEnabled = true;
    private int entityCullingTicks;
    // 玩家眼睛所在位置
    private Vec3d eyeLocation;
    // 是否启用家具调试
    private boolean enableFurnitureDebug;
    // 伤害数字悬浮字可见性
    private DamageVisibility damageVisibility = Config.damageIndicatorDefaultVisibility();
    // 上一次对准的家具
    private BukkitFurniture lastHitFurniture;
    // 缓存的tick
    private int lastHitFurnitureTick;
    // 控制展示实体可见距离
    private double displayEntityViewDistance;
    // 玩家使用的游戏版本
    private GameEdition gameEdition;
    // 客户端协议
    private ProtocolVersion protocolVersion = ProtocolVersion.UNKNOWN;
    // 有概率出现如下情况
    // 客户端发送了stop包，但是仍然在继续破坏且未发出start包
    // 这种情况下可能就会卡无限挖掘状态
    private int awfulBreakFixer;
    // 上一次停止挖掘包发出的时间
    private int preventBreakTick;
    // 用于辨别是否在范围挖掘
    private boolean isRangeMining;
    // 缓存的已接收的地图数据，为了防止动态物品展示框渲染器在渲染地图物品的时候重复发送地图数据导致服务器带宽消耗过大
    private Cache<Object, Boolean> receivedMapData;
    private Set<UniqueKey> obtainedItems;
    // 家具击打记录
    private FurnitureHitData furnitureHitData;
    // 缓存可见的家具光源数据
    private FurnitureLightData furnitureLightData;
    // 是否正在模拟客户端可能缺失的交互逻辑
    // 比如客户端觉得音符盒可以交互，但实际上不可，导致副手的交互包并未发出，最终导致副手的物品逻辑不执行
    private boolean isSimulatingInteraction;
    // 常驻context
    private final PlayerOptionalContext constantContext;
    // 正在打开的 UI
    private BukkitUiWindow uiWindow;
    private volatile DialogSession dialogs;
    // 当前编辑中的告示牌
    private SignEditor signEditor;

    public BukkitServerPlayer(BukkitCraftEngine plugin, @Nullable Channel channel) {
        super();
        this.channel = channel;
        this.plugin = plugin;
        if (channel != null) {
            for (String name : channel.pipeline().names()) {
                ChannelHandler handler = channel.pipeline().get(name);
                if (ConnectionProxy.CLASS.isInstance(handler)) {
                    this.connection = handler;
                    break;
                }
            }
        }
        this.culling = new EntityCulling(this);
        this.constantContext = PlayerOptionalContext.of(this);
    }

    public void markRecipeBookResendPending() {
        this.recipeBookResendPending = true;
    }

    public void resendSkippedRecipeBook() {
        if (!this.recipeBookResendPending) {
            return;
        }
        this.recipeBookResendPending = false;
        Object player = this.minecraftPlayer();
        Object recipeBook = ServerPlayerProxy.INSTANCE.getRecipeBook(player);
        ServerRecipeBookProxy.INSTANCE.sendInitialRecipeBook(recipeBook, player);
    }

    public void setPlayer(org.bukkit.entity.Player player) {
        this.miningTargetPending = true;
        this.lastMiningTargetCheck = Integer.MIN_VALUE;
        this.bukkitPlayer = player;
        this.nmsPlayer = CraftEntityProxy.INSTANCE.getEntity(player);
        this.uuid = player.getUniqueId();
        this.isUUIDVerified = true;
        this.name = player.getName();
        this.entityId = player.getEntityId();
        this.isNameVerified = true;
        this.initPlayStageFields();
        this.equipmentLod = VersionHelper.isOrAbove1_21_2 && Config.enableEquipmentLod() ? new EquipmentLodTracker(this) : null;
        byte[] bytes = player.getPersistentDataContainer().get(KeyUtils.toNamespacedKey(CooldownData.COOLDOWN_KEY), PersistentDataType.BYTE_ARRAY);
        String locale = player.getPersistentDataContainer().get(SELECTED_LOCALE_KEY, PersistentDataType.STRING);
        Double scale = player.getPersistentDataContainer().get(ENTITY_CULLING_DISTANCE_SCALE, PersistentDataType.DOUBLE);
        this.displayEntityViewDistance = Optional.ofNullable(player.getPersistentDataContainer().get(DISPLAY_ENTITY_VIEW_DISTANCE_SCALE, PersistentDataType.DOUBLE)).orElse(1d);
        this.enableEntityCulling = Optional.ofNullable(player.getPersistentDataContainer().get(ENABLE_ENTITY_CULLING, PersistentDataType.BOOLEAN)).orElse(true);
        this.itemModelObfuscationEnabled = !Boolean.FALSE.equals(player.getPersistentDataContainer().get(ITEM_MODEL_OBFUSCATION, PersistentDataType.BOOLEAN));
        this.enableFurnitureDebug = Optional.ofNullable(player.getPersistentDataContainer().get(ENABLE_FURNITURE_DEBUG, PersistentDataType.BOOLEAN)).orElse(false);
        this.damageVisibility = DamageVisibility.byName(player.getPersistentDataContainer().get(DAMAGE_VISIBILITY, PersistentDataType.STRING), Config.damageIndicatorDefaultVisibility());
        this.culling.setDistanceScale(Optional.ofNullable(scale).orElse(1.0));
        this.selectedLocale = TranslationManager.parseLocale(locale);
        this.eyeLocation = getEyePos();
        try {
            this.cooldownData = CooldownData.fromBytes(bytes);
        } catch (IOException e) {
            this.cooldownData = new CooldownData();
            this.plugin.logger().warn("Failed to parse cooldown data", e);
        }
        PlayerInventory inventory = player.getInventory();
        for (ItemStack item : inventory.getContents()) {
            if (!ItemStackUtils.isEmpty(item)) {
                this.obtainedItems.add(UniqueKey.create(BukkitItemManager.instance().wrap(item).id()));
            }
        }
        if (this.gameEdition == null) {
            this.gameEdition = this.plugin.compatibilityManager().isBedrockPlayer(this) ? GameEdition.BEDROCK : GameEdition.JAVA;
        }
    }

    private void initPlayStageFields() {
        this.capturedAttackStrengthTick = Integer.MIN_VALUE;
        this.capturedAttackStrength = 0.0F;
        this.trackedBlockEntityRenderers = new ConcurrentHashMap<>(64);
        this.trackedDynamicBlockEntityRenderers = new ConcurrentHashMap<>(64);
        this.trackedEntities = new ConcurrentHashMap<>(64);
        this.trackedChunks = ConcurrentChainedLong2ReferenceHashTable.createWithCapacity(128, 0.5f);
        this.entityTypeView = ConcurrentChainedInt2ObjectHashTable.createWithCapacity(128, 0.75f);
        this.obtainedItems = new ReferenceOpenHashSet<>(32);
        this.furnitureHitData = new FurnitureHitData();
        this.furnitureLightData = new FurnitureLightData();
        this.receivedMapData = CacheBuilder.newBuilder()
                .weakKeys()
                .expireAfterAccess(Duration.of(10, ChronoUnit.MINUTES))
                .concurrencyLevel(4)
                .build();
    }

    @Override
    public Channel nettyChannel() {
        return this.channel;
    }

    @Override
    public CraftEngine plugin() {
        return this.plugin;
    }

    @Override
    public boolean isMiningBlock() {
        return this.isDestroyingBlock;
    }

    @Override
    public boolean shouldSyncAttribute() {
        long current = gameTicks();
        if (current - this.lastAttributeSyncTime > 20) {
            this.lastAttributeSyncTime = current;
            return true;
        }
        return false;
    }

    @Override
    public boolean isFlying() {
        return platformPlayer().isFlying();
    }

    @Override
    public GameMode gameMode() {
        Enum<?> gameType = (Enum<?>) ServerPlayerGameModeProxy.INSTANCE.getGameModeForPlayer(ServerPlayerProxy.INSTANCE.getGameMode(this.minecraftPlayer()));
        return GameMode.VALUES[gameType.ordinal()];
    }

    @SuppressWarnings("UnstableApiUsage")
    @Override
    public void setGameMode(GameMode gameMode) {
        platformPlayer().setGameMode(Objects.requireNonNull(org.bukkit.GameMode.getByValue(gameMode.id())));
    }

    @Override
    public boolean canBreak(BlockPos pos, @Nullable Object state) {
        return AdventureModeUtils.canBreak(platformPlayer().getInventory().getItemInMainHand(), new Location(platformPlayer().getWorld(), pos.x(), pos.y(), pos.z()), state);
    }

    @Override
    public boolean canPlace(BlockPos pos, @Nullable Object state) {
        return AdventureModeUtils.canPlace(platformPlayer().getInventory().getItemInMainHand(), new Location(platformPlayer().getWorld(), pos.x(), pos.y(), pos.z()), state);
    }

    @Override
    public void sendToast(Component text, Item icon, AdvancementType type) {
        this.plugin.advancementManager().sendToast(this, icon, text, type);
    }

    @Override
    public void sendActionBar(Component text) {
        Object packet = ClientboundSetActionBarTextPacketProxy.INSTANCE.newInstance(ComponentUtils.adventureToMinecraft(text));
        sendPacket(packet);
    }

    @Override
    public void sendTitle(Component title, Component subtitle, int fadeIn, int stay, int fadeOut) {
        Object titlePacket = ClientboundSetTitleTextPacketProxy.INSTANCE.newInstance(ComponentUtils.adventureToMinecraft(title));
        Object subtitlePacket = ClientboundSetSubtitleTextPacketProxy.INSTANCE.newInstance(ComponentUtils.adventureToMinecraft(subtitle));
        Object timePacket = ClientboundSetTitlesAnimationPacketProxy.INSTANCE.newInstance(fadeIn, stay, fadeOut);
        sendPackets(titlePacket, subtitlePacket, timePacket);
    }

    @Override
    public void sendMessage(Component text, boolean overlay) {
        if (this.channel == null) {
            return;
        }
        if (!VersionHelper.isOrAbove1_21_6) {
            this.sendPacket(ClientboundSystemChatPacketProxy.INSTANCE.newInstance(ComponentUtils.adventureToMinecraft(text), overlay));
            return;
        }
        FriendlyByteBuf packet = new FriendlyByteBuf(Unpooled.buffer());
        try {
            packet.writeVarInt(this.plugin.platform().packetIds().clientboundSystemChatPacket());
            packet.writeComponent(text);
            packet.writeBoolean(overlay);
            this.sendPacket(packet);
        } catch (Throwable t) {
            packet.release();
            throw t;
        }
    }

    @Override
    public boolean showDialog(Dialog dialog) {
        return this.getOrCreateDialogSession().show(dialog);
    }

    @Override
    public boolean showDialog(Key key) {
        return this.getOrCreateDialogSession().show(key);
    }

    @Override
    public void closeDialog() {
        if (!VersionHelper.isOrAbove1_21_6 || this.encoderState != ConnectionState.PLAY) {
            return;
        }
        Object packet = ClientboundClearDialogPacketProxy.PACKET;
        DialogSession session = this.dialogs;
        if (session == null) {
            this.sendPacket(packet);
            return;
        }
        session.close(packet);
    }

    @Override
    @ApiStatus.Internal
    public synchronized DialogSession getOrCreateDialogSession() {
        DialogSession session = this.dialogs;
        if (session == null) {
            session = new DialogSession(this);
            this.dialogs = session;
        }
        return session;
    }

    @Nullable
    @ApiStatus.Internal
    public DialogSession dialogSession() {
        return this.dialogs;
    }

    @ApiStatus.Internal
    public void discardDialog() {
        DialogSession session = this.dialogs;
        if (session != null) {
            session.clear();
        }
    }

    @Override
    public void setIsSimulatingInteraction(boolean isSimulating) {
        this.isSimulatingInteraction = isSimulating;
    }

    @Override
    public boolean isSimulatingInteraction() {
        return this.isSimulatingInteraction;
    }

    @Override
    public boolean updateLastSuccessfulInteractionTick(int tick) {
        if (this.lastSuccessfulInteraction != tick) {
            this.lastSuccessfulInteraction = tick;
            return true;
        } else {
            return false;
        }
    }

    @Override
    public int lastSuccessfulInteractionTick() {
        return this.lastSuccessfulInteraction;
    }

    @Override
    public void updateLastInteractEntityTick(@NotNull InteractionHand hand) {
        if (hand == InteractionHand.MAIN_HAND) {
            this.lastInteractEntityWithMainHand = gameTicks();
        } else {
            this.lastInteractEntityWithOffHand = gameTicks();
        }
    }

    @Override
    public boolean lastInteractEntityCheck(@NotNull InteractionHand hand) {
        if (hand == InteractionHand.MAIN_HAND) {
            return gameTicks() == this.lastInteractEntityWithMainHand;
        } else {
            return gameTicks() == this.lastInteractEntityWithOffHand;
        }
    }

    @Override
    public int gameTicks() {
        return this.gameTicks;
    }

    public void captureAttackStrength(float strength) {
        this.capturedAttackStrengthTick = this.gameTicks;
        this.capturedAttackStrength = Math.clamp(strength, 0.0F, 1.0F);
    }

    public float capturedAttackStrength() {
        if (this.capturedAttackStrengthTick != this.gameTicks) return 0.0F;
        return this.capturedAttackStrength;
    }

    @Override
    public boolean hasInteractionInThisTick() {
        return this.gameTicks == this.lastSuccessfulInteraction;
    }

    @Override
    public void swingHand(InteractionHand hand) {
        Object nmsHand = hand == InteractionHand.MAIN_HAND ? InteractionHandProxy.MAIN_HAND : InteractionHandProxy.OFF_HAND;
        if (VersionHelper.isOrAbove26_3) {
            LivingEntityProxy.INSTANCE.swing(minecraftPlayer(), nmsHand, SwingAnimationProxy.DEFAULT, true);
        } else {
            LivingEntityProxy.INSTANCE.swing(minecraftPlayer(), nmsHand, true);
        }
    }

    @Override
    public boolean hasPermission(String permission) {
        return platformPlayer().hasPermission(permission);
    }

    @Override
    public boolean discoverRecipe(Key recipe) {
        return platformPlayer().discoverRecipe(KeyUtils.toNamespacedKey(recipe));
    }

    @Override
    public boolean hasDiscoveredRecipe(Key recipe) {
        Object recipeBook = ServerPlayerProxy.INSTANCE.getRecipeBook(minecraftPlayer());
        Object recipeKey = BukkitRecipeManager.instance().minecraftRecipeKey(recipe);
        if (VersionHelper.isOrAbove1_21_2) {
            return ServerRecipeBookProxy.INSTANCE.contains(recipeBook, recipeKey);
        }
        return RecipeBookProxy.INSTANCE.contains(recipeBook, recipeKey);
    }

    @Override
    public boolean canInstabuild() {
        Object abilities = PlayerProxy.INSTANCE.getAbilities(minecraftPlayer());
        return AbilitiesProxy.INSTANCE.isInstantBuild(abilities);
    }

    @Override
    public String name() {
        return this.name;
    }

    @Override
    public boolean isNameVerified() {
        return this.isNameVerified;
    }

    @Override
    public void setUnverifiedName(String name) {
        if (this.isNameVerified) return;
        this.name = name;
    }

    @Override
    public void setVerifiedName(String name) {
        if (this.isNameVerified) return;
        this.name = name;
        this.isNameVerified = true;
    }

    @Override
    public UUID uuid() {
        return this.uuid;
    }

    @Override
    public boolean isUUIDVerified() {
        return this.isUUIDVerified;
    }

    @Override
    public void setUnverifiedUUID(UUID uuid) {
        if (this.isUUIDVerified) return;
        this.uuid = uuid;
    }

    @Override
    public void setVerifiedUUID(UUID uuid) {
        if (this.isUUIDVerified) return;
        this.uuid = uuid;
        this.isUUIDVerified = true;
    }

    @Override
    public PropertyMap propertyMap() {
        return this.propertyMap;
    }

    @Override
    public void setPropertyMap(PropertyMap map) {
        this.propertyMap = map;
    }

    @Override
    public void playSound(Key sound, SoundSource source, float volume, float pitch) {
        sendSoundPacket(x(), y(), z(), sound, source, volume, pitch);
    }

    @Override
    public void playSound(Position pos, Key sound, SoundSource source, float volume, float pitch) {
        sendSoundPacket(pos.x(), pos.y(), pos.z(), sound, source, volume, pitch);
    }

    private void sendSoundPacket(double x, double y, double z, Key sound, SoundSource source, float volume, float pitch) {
        Object packet = ClientboundSoundPacketProxy.INSTANCE.newInstance(
                SoundUtils.getOrCreateSoundHolder(sound),
                SoundUtils.toNMS(source),
                x, y, z,
                volume, pitch,
                RandomUtils.generateRandomLong()
        );
        sendPacket(packet);
    }

    @Override
    public void giveItem(Item item, boolean spawnFakeEntity) {
        PlayerUtils.giveItem(this, item.count(), item, spawnFakeEntity);
    }

    @Override
    public void closeInventory() {
        platformPlayer().closeInventory();
    }

    @Nullable
    public BukkitUiWindow uiWindow() {
        return this.uiWindow;
    }

    @Nullable
    public SignEditor signEditor() {
        return this.signEditor;
    }

    public void signEditor(@Nullable SignEditor editor) {
        this.signEditor = editor;
    }

    public void closeSignEditor() {
        SignEditor editor = this.signEditor;
        if (editor != null) {
            editor.close();
        }
    }

    public synchronized void bindUiWindow(@NotNull BukkitUiWindow window) {
        if (this.uiWindow != null) {
            throw new IllegalStateException("The viewer already has a bound window");
        }
        this.uiWindow = window;
    }

    public synchronized void unbindUiWindow(@NotNull BukkitUiWindow window) {
        if (this.uiWindow == window) {
            this.uiWindow = null;
        }
    }

    public void retireUiWindow() {
        BukkitUiWindow window = this.uiWindow;
        if (window != null) {
            window.retire();
        }
    }

    @Override
    public void simulatePacket(Object packet) {
        if (this.channel == null || !this.channel.isOpen()) {
            ReferenceCountUtil.release(packet);
            return;
        }
        ChannelPipeline pipeline = this.channel.pipeline();
        ChannelHandlerContext context = pipeline.get("via-encoder") != null ? pipeline.context("via-decoder") : null;
        if (context == null) {
            context = pipeline.context("ps_decoder_transformer");
        }
        if (context == null) {
            context = pipeline.context("decompress");
        }
        if (context == null) {
            context = pipeline.context("decrypt");
        }
        if (context == null) {
            context = pipeline.context("splitter");
        }
        if (context == null) {
            ReferenceCountUtil.release(packet);
            return;
        }
        context.fireChannelRead(packet);
    }

    @Override
    public void sendPacket(Object packet) {
        if (this.channel != null) {
            this.channel.writeAndFlush(packet);
        }
    }

    @Override
    public void sendPackets(Object[] packets) {
        if (this.channel == null || packets.length == 0) {
            return;
        }
        for (Object packet : packets) {
            this.channel.write(packet);
        }
        this.channel.flush();
    }

    @Override
    public void sendPackets(Object first, Object second) {
        if (this.channel == null) {
            return;
        }
        this.channel.write(first);
        this.channel.write(second);
        this.channel.flush();
    }

    @Override
    public void sendPackets(Object first, Object second, Object third) {
        if (this.channel == null) {
            return;
        }
        this.channel.write(first);
        this.channel.write(second);
        this.channel.write(third);
        this.channel.flush();
    }

    @Override
    public void sendPackets(Object first, Object second, Object third, Object fourth) {
        if (this.channel == null) {
            return;
        }
        this.channel.write(first);
        this.channel.write(second);
        this.channel.write(third);
        this.channel.write(fourth);
        this.channel.flush();
    }

    @Override
    public void sendBundlePacket(List<?> packets) {
        if (this.channel != null) {
            this.channel.writeAndFlush(ClientboundBundlePacketProxy.INSTANCE.newInstance(packets));
        }
    }

    @Override
    public void sendCustomPacket(ClientCustomPacket packet) {
        ClientCustomPacketType<? extends ClientCustomPacket> type = BuiltInRegistries.CLIENTBOUND_CUSTOM_PACKET.getValue(packet.id());
        if (type == null || !type.checkPermission(this)) {
            return;
        }
        this.sendPacket(PacketUtils.createClientboundCustomPayloadPacket(packet.id(), packet.encode()));
    }

    @Override
    public void sendCustomPackets(List<? extends ClientCustomPacket> packets) {
        for (ClientCustomPacket packet : packets) {
            sendCustomPacket(packet);
        }
    }

    @Override
    public void kick(@Nullable Component message) {
        Object reason = message != null ? ComponentUtils.adventureToMinecraft(message) : null;
        if (this.encoderState == ConnectionState.HANDSHAKING || this.encoderState == ConnectionState.STATUS) {
            ConnectionProxy.INSTANCE.disconnect(this.connection(), reason);
            return;
        }
        if (this.encoderState == ConnectionState.LOGIN) {
            this.sendPacket(ClientboundLoginDisconnectPacketProxy.INSTANCE.newInstance(reason));
            ConnectionProxy.INSTANCE.disconnect(this.connection(), reason);
            return;
        }
        Object kickPacket = ClientboundDisconnectPacketProxy.INSTANCE.newInstance(reason);
        this.channel.writeAndFlush(kickPacket)
                .addListener(future -> ConnectionProxy.INSTANCE.disconnect(this.connection(), reason))
                .addListener(ChannelFutureListener.FIRE_EXCEPTION_ON_FAILURE);
        this.channel.config().setAutoRead(false);
        Runnable handleDisconnection = () -> ConnectionProxy.INSTANCE.handleDisconnection(this.connection());
        if (VersionHelper.hasFoliaPatch) {
            org.bukkit.entity.Player player = platformPlayer();
            if (player == null) {
                // 配置阶段尚未绑定玩家实体，连接清理由全局线程处理。
                this.plugin.scheduler().platform().run(handleDisconnection);
            } else {
                this.plugin.scheduler().platform().run(handleDisconnection, null, player);
            }
        } else {
            BlockableEventLoopProxy.INSTANCE.scheduleOnMain(MinecraftServerProxy.INSTANCE.getServer(), handleDisconnection);
        }
    }

    @Override
    public ConnectionState decoderState() {
        return this.decoderState;
    }

    @Override
    public ConnectionState encoderState() {
        return this.encoderState;
    }

    @Override
    public World clientSideWorld() {
        return this.clientSideWorld;
    }

    @Override
    public void setClientSideWorld(World world) {
        this.clientSideWorld = world;
    }

    public double clientSideMaxHealth() {
        return this.clientSideMaxHealth;
    }

    public void setClientSideMaxHealth(double maxHealth) {
        this.clientSideMaxHealth = maxHealth;
    }

    public void setConnectionState(ConnectionState connectionState) {
        this.encoderState = connectionState;
        this.decoderState = connectionState;
    }

    public void setDecoderState(ConnectionState decoderState) {
        this.decoderState = decoderState;
    }

    public void setEncoderState(ConnectionState encoderState) {
        this.encoderState = encoderState;
        if (encoderState != ConnectionState.PLAY) {
            this.discardDialog();
        }
    }

    @Override
    public void resendChunks() {
        if (!VersionHelper.hasPaperPatch) return;
        Object chunkLoader = ServerPlayerProxy.INSTANCE.getChunkLoader(minecraftPlayer());
        LongOpenHashSet sentChunks = RegionizedPlayerChunkLoaderProxy.PlayerChunkLoaderDataProxy.INSTANCE.getSentChunks(chunkLoader);
        if (sentChunks.isEmpty()) {
            return;
        }
        sentChunks = sentChunks.clone();
        Object serverLevel = CraftWorldProxy.INSTANCE.getWorld(platformPlayer().getWorld());
        Object lightEngine = BlockAndLightGetterProxy.INSTANCE.getLightEngine(serverLevel);
        Object chunkSource = ServerLevelProxy.INSTANCE.getChunkSource(serverLevel);
        for (long chunkPos : sentChunks) {
            int chunkX = (int) chunkPos;
            int chunkZ = (int) (chunkPos >> 32);
            Object levelChunk = ChunkSourceProxy.INSTANCE.getChunk(chunkSource, chunkX, chunkZ, false);
            Object packet = ClientboundLevelChunkWithLightPacketProxy.INSTANCE.newInstance(levelChunk, lightEngine, null, null);
            sendPacket(packet);
        }
    }

    public void tick() {
        // 还没上线或是已经离线
        Object serverPlayer = minecraftPlayer();
        if (serverPlayer == null) return;

        // 更新玩家游戏刻
        this.gameTicks = ServerPlayerGameModeProxy.INSTANCE.getGameTicks(ServerPlayerProxy.INSTANCE.getGameMode(serverPlayer));

        // 更新CE UI
        BukkitUiWindow window = this.uiWindow;
        if (window != null) {
            window.tick();
        }
        if (this.gameTicks % 20 == 0) {
            DialogSession session = this.dialogs;
            if (session != null) {
                session.expire();
            }
            this.updateGUI(serverPlayer);
            if (this.signEditor != null) {
                this.signEditor.checkDistance();
            }
        }

        // 家具调试模式
        if (this.enableFurnitureDebug) {
            BukkitFurniture furniture = CraftEngineFurniture.rayTrace(platformPlayer());
            boolean forceShow = furniture != this.lastHitFurniture;
            if (forceShow) {
                this.lastHitFurnitureTick = 0;
            } else {
                this.lastHitFurnitureTick++;
                if (this.lastHitFurnitureTick % 30 == 0) {
                    forceShow = true;
                }
            }
            this.lastHitFurniture = furniture;
            if (forceShow) {
                this.sendActionBar(furniture == null ? Component.empty() : Component.text(furniture.id().asString() + " | Colliders: " + furniture.colliders().size()));
            }
            if (furniture != null && forceShow) {
                FurnitureVariant currentVariant = furniture.currentVariant();
                List<AABB> aabbs = new ArrayList<>();
                for (FurnitureHitBoxConfig<?> config : currentVariant.hitBoxConfigs()) {
                    config.prepareBoundingBox(furniture.position(), aabbs::add, true);
                }
                Key endRod = Key.of("soul_fire_flame");
                for (AABB aabb : aabbs) {
                    for (Vec3d point : aabb.getEdgePoints(0.125)) {
                        this.playParticle(endRod, point.x, point.y, point.z);
                    }
                }
            }
        }

        // 更新眼睛位置
        {
            this.eyeLocation = getEyePos(serverPlayer);
        }

        // 本tick内有挥手
        if (hasSwingHand()) {
            if (this.gameTicks - this.preventBreakTick >= 3) {
                // 连续挥手且没被重置
                // 原版有的，方块挖掘间隔。除非是秒破，否则必走此延迟
                if (this.gameTicks - this.lastSuccessfulBreak > 5) {
                    if (this.isDestroyingBlock) {
                        this.tickBlockDestroy(serverPlayer);
                    } else {
                        // 连续挥手且没被重置
                        if (++this.awfulBreakFixer >= 4 && !isAdventureMode()) {
                            this.awfulBreakFixer = 0;
                            Object hitResult = rayTrace(serverPlayer, getCachedInteractionRange());
                            if (!BlockHitResultProxy.INSTANCE.isMiss(hitResult)) {
                                Object blockPos = BlockHitResultProxy.INSTANCE.getBlockPos(hitResult);
                                BlockPos hitPos = LocationUtils.fromBlockPos(blockPos);
                                Object blockState = BlockGetterProxy.INSTANCE.getBlockState(EntityProxy.INSTANCE.getLevel(serverPlayer), blockPos);
                                ImmutableBlockState customState = BlockStateUtils.getOptionalCustomBlockState(blockState).orElse(null);
                                this.startMiningBlock(hitPos, blockState, customState);
                            }
                        }
                    }
                }
            }
            this.swingHandAck = false;
        }

        // 射线追踪以预判挖掘属性
        int miningInterval = Config.miningPredictionInterval();
        if (miningInterval > 0 && !this.isDestroyingBlock && this.miningTargetPending && this.gameTicks - this.lastMiningTargetCheck >= miningInterval) {
            this.miningTargetPending = false;
            this.lastMiningTargetCheck = this.gameTicks;
            Object hit = this.rayTrace(serverPlayer, this.getCachedInteractionRange());
            boolean canBreak = true;
            if (!BlockHitResultProxy.INSTANCE.isMiss(hit)) {
                Object pos = BlockHitResultProxy.INSTANCE.getBlockPos(hit);
                Object state = BlockGetterProxy.INSTANCE.getBlockState(EntityProxy.INSTANCE.getLevel(serverPlayer), pos);
                canBreak = !BlockStateUtils.isCustomBlock(state);
            }
            if (this.clientSideCanBreak != canBreak) {
                this.setClientSideCanBreakBlock(canBreak);
            }
        }

        // 实体剔除更新相机位置
        if (Config.enableEntityCulling()) {
            this.firstPersonCameraVec3 = this.eyeLocation;
            int distance = 4;
            if (VersionHelper.isOrAbove1_21_6) {
                Object vehicle = EntityProxy.INSTANCE.getVehicle(serverPlayer);
                if (vehicle != null && EntityProxy.INSTANCE.getType(vehicle) == EntityTypesProxy.HAPPY_GHAST) {
                    distance = 8;
                }
            }

            float pitch = MiscUtils.toRadians(EntityProxy.INSTANCE.getXRot(serverPlayer));
            float yaw = MiscUtils.toRadians(EntityProxy.INSTANCE.getYRot(serverPlayer));
            float y = -MiscUtils.sin(pitch);
            float xz = MiscUtils.cos(pitch);
            float x = -xz * MiscUtils.sin(yaw);
            float z = xz * MiscUtils.cos(yaw);
            this.thirdPersonCameraVec3 = this.eyeLocation.subtract(x * distance, y * distance, z * distance);
        }
    }

    public void asyncTick() {
        if (this.hasBedrockExtension) {
            this.tickBetterHud();
        } else if (this.betterHud != null) {
            this.clearBetterHud();
        }
        EquipmentLodTracker tracker = this.equipmentLod;
        if (tracker != null && !Config.disableItemOperations()) {
            Object position = EntityProxy.INSTANCE.getPosition(minecraftEntity());
            tracker.asyncTick(Vec3Proxy.INSTANCE.getX(position), Vec3Proxy.INSTANCE.getY(position), Vec3Proxy.INSTANCE.getZ(position));
        }
    }

    @Override
    public void entityCullingTick() {
        this.culling.restoreTokenOnTick();
        if (this.firstPersonCameraVec3 == null || this.thirdPersonCameraVec3 == null) {
            return;
        }
        boolean useRayTracing = Config.entityCullingRayTracing();
        if (this.enableEntityCulling) {
            if (++this.entityCullingTicks < Config.entityCullingCheckInterval()) {
                return;
            }
            this.entityCullingTicks = 0;
            for (CullableHolder cullableObject : this.trackedBlockEntityRenderers.values()) {
                cullEntity(useRayTracing, cullableObject);
            }
            for (CullableHolder cullableObject : this.trackedDynamicBlockEntityRenderers.values()) {
                cullEntity(useRayTracing, cullableObject);
            }
            for (CullableHolder cullableObject : this.trackedEntities.values()) {
                cullEntity(useRayTracing, cullableObject);
            }
        } else {
            for (CullableHolder cullableObject : this.trackedBlockEntityRenderers.values()) {
                cullableObject.setShown(this, true);
            }
            for (CullableHolder cullableObject : this.trackedDynamicBlockEntityRenderers.values()) {
                cullableObject.setShown(this, true);
            }
            for (CullableHolder cullableObject : this.trackedEntities.values()) {
                cullableObject.setShown(this, true);
            }
        }
    }

    private void cullEntity(boolean useRayTracing, CullableHolder cullableObject) {
        if (cullableObject.forceVisible) {
            cullableObject.setShown(this, true);
            return;
        }
        CullingData cullingData = cullableObject.cullable.cullingData();
        if (cullingData == null) {
            cullableObject.setShown(this, true);
            return;
        }
        // 之前可见
        if (cullableObject.isShown) {
            // 第一人称可见时结果已与第三人称无关
            if (!this.culling.isVisible(cullingData, this.firstPersonCameraVec3, useRayTracing) && !this.culling.isVisible(cullingData, this.thirdPersonCameraVec3, useRayTracing)) {
                cullableObject.setShown(this, false);
            }
        }
        // 之前不可见
        else {
            // 隐藏对象在额度耗尽时无法显示，跳过本轮可见性计算；已显示对象仍需检查是否隐藏。
            boolean limit = Config.enableEntityCullingRateLimiting();
            if (limit && !this.culling.hasToken()) {
                return;
            }
            // 但是第一人称可见了
            if (this.culling.isVisible(cullingData, this.firstPersonCameraVec3, useRayTracing)) {
                // 下次再说
                if (limit && !this.culling.takeToken()) {
                    return;
                }
                cullableObject.setShown(this, true);
                return;
            }
            if (this.culling.isVisible(cullingData, this.thirdPersonCameraVec3, useRayTracing)) {
                // 下次再说
                if (limit && !this.culling.takeToken()) {
                    return;
                }
                cullableObject.setShown(this, true);
            }
            // 仍然不可见
        }
    }

    private void updateGUI(Object serverPlayer) {
        Object containerMenu = PlayerProxy.INSTANCE.getContainerMenu(serverPlayer);
        if (containerMenu == PlayerProxy.INSTANCE.getInventoryMenu(serverPlayer)) return;

        List<Object> slots = AbstractContainerMenuProxy.INSTANCE.getSlots(containerMenu);
        if (slots.isEmpty()) return;
        Object container = SlotProxy.INSTANCE.getContainer(slots.getFirst());
        if (!(container instanceof DelegatingContainer delegatingContainer)) return;
        if (!(delegatingContainer.getContainer() instanceof BukkitContainer bukkitContainer)) return;

        InventoryHolder holder = bukkitContainer.getOwner();
        if (holder instanceof CraftEngineGUIHolder guiHolder) {
            guiHolder.gui().onTimer();
        }
        if (holder instanceof WorldlyContainerHolder itemStorage) {
            WorldPosition pos = itemStorage.pos();
            if (!canInteractPoint(pos.toVec3d(), 4d)) {
                ServerPlayerProxy.INSTANCE.closeContainer(serverPlayer);
            }
        }
    }

    public boolean canInteractWithBlock(BlockPos pos, double distance) {
        double d = this.getCachedInteractionRange() + distance;
        return (new AABB(pos)).distanceToSqr(this.eyeLocation) < d * d;
    }

    @Override
    public boolean canInteractPoint(Vec3d pos, double distance) {
        double d = this.getCachedInteractionRange() + distance;
        return Vec3d.distanceToSqr(this.eyeLocation, pos) < d * d;
    }

    @Override
    public float getDestroyProgress(Object blockState, BlockPos pos) {
        Optional<ImmutableBlockState> optionalCustomState = BlockStateUtils.getOptionalCustomBlockState(blockState);
        float progress = BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.getDestroyProgress(blockState, minecraftPlayer(), CraftWorldProxy.INSTANCE.getWorld(platformPlayer().getWorld()), LocationUtils.toBlockPos(pos));
        if (optionalCustomState.isPresent()) {
            ImmutableBlockState customState = optionalCustomState.get();
            Item tool = getItemInHand(InteractionHand.MAIN_HAND);
            // 如果自定义方块在服务端侧未使用正确的工具，那么需要还原挖掘速度
            if (!BlockStateUtils.isCorrectTool(customState, tool)) {
                progress *= customState.settings().incorrectToolSpeed();
            }
        }
        return progress;
    }

    public void markMiningTargetPending() {
        this.miningTargetPending = true;
    }

    public void startBedrockVanillaMining(BlockPos pos, Object state) {
        this.startMiningBlock(pos, state, null);
        this.awaitingVanillaMiningStart = this.isDestroyingBlock;
    }

    public void startMiningBlock(BlockPos pos, @NotNull Object state, @Nullable ImmutableBlockState customState) {
        boolean custom = customState != null;
        boolean canInstantBreak = this.getDestroyProgress(state, pos) >= 1f;
        BlockPos previousPos = this.destroyPos;

        this.awaitingVanillaMiningStart = false;
        this.miningProgress = 0;
        this.awfulBreakFixer = 0;
        // 准备开始破坏方块
        if (canInstantBreak) {
            this.destroyPos = null;
            this.destroyedState = null;
            this.isDestroyingBlock = false;
            this.serverControlledMining = false;
        } else {
            if (previousPos != null && !pos.equals(previousPos)) {
                this.broadcastDestroyProgress(previousPos, -1f);
            }
            this.destroyPos = pos;
            this.destroyedState = state;
            this.isDestroyingBlock = true;
            this.serverControlledMining = custom;
        }

        if (custom) {
            ParticleConfig hitParticle = customState.settings().particles().hitParticle();
            if (hitParticle != null
                    && !canInstantBreak
                    && !this.canInstabuild()
                    && (!pos.equals(previousPos) || this.gameTicks - this.lastHitBlockTime >= HIT_BLOCK_INTERVAL)
                    && !BukkitItemUtils.isDebugStick(this.getItemInHand(InteractionHand.MAIN_HAND))) {
                Object player = this.minecraftPlayer();
                Object hitResult = this.rayTrace(player, this.getCachedInteractionRange());
                if (!BlockHitResultProxy.INSTANCE.isMiss(hitResult)
                        && LocationUtils.toBlockPos(pos).equals(BlockHitResultProxy.INSTANCE.getBlockPos(hitResult))
                        && this.sendMiningHitParticle(hitParticle, player, state, hitResult)) {
                    this.lastHitBlockTime = this.gameTicks;
                }
            }
            // 如果是自定义方块且秒破
            if (canInstantBreak && customState.settings().particles().breakParticle() == null) {
                BlockStateWrapper vanillaBlockState = customState.visualBlockState();
                // 通常不会null
                if (vanillaBlockState != null) {
                    // 如果客户端觉得这个方块不能秒破，那么应该给客户端补发一个level event以正确渲染声音和粒子
                    // 客户端觉得不能秒破有两种情况：
                    // 1. 此时客户端觉得自己挖掘速度为0
                    boolean attributeCannotBreak = VersionHelper.isOrAbove1_20_5 && !this.clientSideCanBreak;
                    // 2. 客户端侧的方块就是不能秒破
                    if (attributeCannotBreak || getDestroyProgress(vanillaBlockState.minecraftState(), pos) < 1f) {
                        Object levelEventPacket = ClientboundLevelEventPacketProxy.INSTANCE.newInstance(WorldEvents.BLOCK_BREAK_EFFECT, LocationUtils.toBlockPos(pos), BlockStateUtils.blockStateToId(state), false);
                        sendPacket(levelEventPacket);
                    }
                }
            }
        } else {
            // 客户端此时觉得自己不能秒破，但实际可以秒破
            if (canInstantBreak && VersionHelper.isOrAbove1_20_5 && !this.clientSideCanBreak) {
                Object levelEventPacket = ClientboundLevelEventPacketProxy.INSTANCE.newInstance(
                        WorldEvents.BLOCK_BREAK_EFFECT, LocationUtils.toBlockPos(pos), BlockStateUtils.blockStateToId(state), false);
                sendPacket(levelEventPacket);
            }
        }

        // 对于原版方块不影响属性，对于自定义方块需要影响
        setClientSideCanBreakBlock(!custom || canInstantBreak);
    }

    @Override
    public void setClientSideCanBreakBlock(boolean canBreak) {
        // 超过1秒就强制同步一次属性
        if (this.clientSideCanBreak == canBreak && !shouldSyncAttribute()) {
            return;
        }
        this.clientSideCanBreak = canBreak;
        if (VersionHelper.isOrAbove1_20_5) {
            Object serverPlayer = minecraftPlayer();
            Object attributeInstance = LivingEntityProxy.INSTANCE.getAttribute(serverPlayer, AttributesProxy.BLOCK_BREAK_SPEED);
            sendPacket(ClientboundUpdateAttributesPacketProxy.INSTANCE.newInstance$0(entityId(), Lists.newArrayList(attributeInstance)));
        } else {
            if (canBreak) {
                resetEffect(MobEffectsProxy.MINING_FATIGUE);
                resetEffect(MobEffectsProxy.HASTE);
            } else {
                Object fatiguePacket = MobEffectUtils.createPacket(MobEffectsProxy.MINING_FATIGUE, entityId(), (byte) 9, -1, false, false, false);
                Object hastePacket = MobEffectUtils.createPacket(MobEffectsProxy.HASTE, entityId(), (byte) 0, -1, false, false, false);
                sendPackets(fatiguePacket, hastePacket);
            }
        }
    }

    // 客户端完成破坏方块
    @Override
    public void finishMiningBlock() {
        clearActiveDestroyProgress(false);
        this.miningProgress = 0f;
        this.isDestroyingBlock = false;
        this.swingHandAck = false;
        this.destroyedState = null;
        this.destroyPos = null;
        this.serverControlledMining = false;
        this.awaitingVanillaMiningStart = false;
        this.awfulBreakFixer = 0;
    }

    // 通过丢弃物品/右键方块/右键实体触发，会给几tick的挖掘冷却期
    @Override
    public void stopMiningBlock() {
        this.finishMiningBlock();
        this.preventBreakTick = gameTicks();
    }

    // 客户端放弃破坏方块
    // 首次放弃的时候，只重置进度
    // 因为可以断断续续挖
    @Override
    public void abortMiningBlock() {
        this.isDestroyingBlock = false;
        if (this.awaitingVanillaMiningStart || (this.serverControlledMining && !BlockStateUtils.isCustomBlock(this.destroyedState))) {
            this.finishMiningBlock();
            return;
        }
        this.swingHandAck = false;
        this.miningProgress = 0;
        this.awfulBreakFixer = 0;
        BlockPos pos = this.destroyPos;
        if (pos != null && this.serverControlledMining) {
            this.broadcastDestroyProgress(pos, -1f);
        }
    }

    @Override
    public void preventMiningBlock() {
        this.setClientSideCanBreakBlock(false);
        this.abortMiningBlock();
        this.isDestroyingBlock = false;
        this.destroyedState = null;
        this.destroyPos = null;
        this.serverControlledMining = false;
    }

    @Override
    public boolean clientSideCanBreak() {
        return this.clientSideCanBreak;
    }

    private void resetEffect(Object mobEffect) {
        Object effectInstance = ServerPlayerProxy.INSTANCE.getEffect$legacy(minecraftPlayer(), mobEffect);
        Object packet;
        if (effectInstance != null) {
            packet = ClientboundUpdateMobEffectPacketProxy.INSTANCE.newInstance(entityId(), effectInstance);
        } else {
            packet = ClientboundRemoveMobEffectPacketProxy.INSTANCE.newInstance$legacy(entityId(), mobEffect);
        }
        sendPacket(packet);
    }

    private boolean sendMiningHitParticle(ParticleConfig particle, Object player, Object blockState, Object hitResult) {
        if (EntityProxy.INSTANCE.isSpectator(player)) {
            return false;
        }
        Object packet = ParticleUtils.createHitParticlePacket(particle, EntityProxy.INSTANCE.getLevel(player), blockState, hitResult);
        if (packet == null) {
            return false;
        }
        this.sendPacket(packet);
        return true;
    }

    private void tickBlockDestroy(Object serverPlayer) {
        int currentTick = gameTicks();
        Object destroyedState = this.destroyedState;
        if (destroyedState == null) return;

        // 进行实现追踪找到指向的方块
        Object hitResult = rayTrace(serverPlayer, getCachedInteractionRange());
        if (BlockHitResultProxy.INSTANCE.isMiss(hitResult)) return;
        Object blockPos = BlockHitResultProxy.INSTANCE.getBlockPos(hitResult);
        BlockPos hitPos = LocationUtils.fromBlockPos(blockPos);
        // 如果命中点位和网络包设置的不同，那么不继续tick
        if (!hitPos.equals(this.destroyPos)) {
            if (this.awaitingVanillaMiningStart || (this.serverControlledMining && !BlockStateUtils.isCustomBlock(destroyedState))) {
                this.finishMiningBlock();
                return;
            }
            Object blockState = BlockGetterProxy.INSTANCE.getBlockState(EntityProxy.INSTANCE.getLevel(serverPlayer), blockPos);
            ImmutableBlockState customState = BlockStateUtils.getOptionalCustomBlockState(blockState).orElse(null);
            this.startMiningBlock(hitPos, blockState, customState);
            return;
        }

        if (this.awaitingVanillaMiningStart) {
            Object gameMode = ServerPlayerProxy.INSTANCE.getGameMode(serverPlayer);
            if (!ServerPlayerGameModeProxy.INSTANCE.isDestroyingBlock(gameMode) || !blockPos.equals(ServerPlayerGameModeProxy.INSTANCE.getDestroyPos(gameMode))) {
                return;
            }
            this.awaitingVanillaMiningStart = false;
            this.serverControlledMining = true;
        }

        // check item in hand
        BukkitItem item = this.getItemInHand(InteractionHand.MAIN_HAND);
        ImmutableBlockState customState = BlockStateUtils.getNullableCustomBlockState(destroyedState);

        // 发送破坏中音效
        if (currentTick - this.lastHitBlockTime >= HIT_BLOCK_INTERVAL) {
            // 手上物品不是debug棒
            if (!BukkitItemUtils.isDebugStick(item) && !canInstabuild()) {
                Object soundType = SoundUtils.getSoundType(destroyedState);
                Object soundEvent = SoundUtils.getHitSound(soundType);
                if (soundEvent != null) {
                    Object soundPacket = ClientboundSoundPacketProxy.INSTANCE.newInstance(
                            HolderProxy.INSTANCE.direct(soundEvent),
                            SoundSourceProxy.BLOCKS,
                            hitPos.x(), hitPos.y(), hitPos.z(),
                            0.5F, 0.5F,
                            RandomUtils.generateRandomLong()
                    );
                    sendPacket(soundPacket);
                }
                if (this.serverControlledMining && customState != null) {
                    ParticleConfig hitParticle = customState.settings().particles().hitParticle();
                    if (hitParticle != null) {
                        this.sendMiningHitParticle(hitParticle, serverPlayer, destroyedState, hitResult);
                    }
                }
            }
            this.lastHitBlockTime = currentTick;
        }

        if (!this.serverControlledMining) {
            return;
        }
        if (customState == null && (BlockStateUtils.isCustomBlock(destroyedState) || BlockGetterProxy.INSTANCE.getBlockState(EntityProxy.INSTANCE.getLevel(serverPlayer), blockPos) != destroyedState)) {
            this.finishMiningBlock();
            return;
        }

        Object gameMode = ServerPlayerProxy.INSTANCE.getGameMode(serverPlayer);
        ServerPlayerGameModeProxy.INSTANCE.setIsDestroyingBlock(gameMode, false);
        if (!item.isEmpty() && this.canInstabuild() && !ItemStackUtils.canBreakBlockInCreativeMode(item)) {
            return;
        }

        this.miningProgress += this.getDestroyProgress(destroyedState, hitPos);
        this.broadcastDestroyProgress(hitPos, this.miningProgress);
        if (this.miningProgress < 1f) {
            return;
        }

        boolean breakResult = false;
        if (customState != null && this.isAdventureMode() && Config.simplifyAdventureBreakCheck()) {
            if (this.canBreak(hitPos, customState.visualBlockState().minecraftState())) {
                Object abilities = PlayerProxy.INSTANCE.getAbilities(serverPlayer);
                try {
                    AbilitiesProxy.INSTANCE.setMayBuild(abilities, true);
                    breakResult = ServerPlayerGameModeProxy.INSTANCE.destroyBlock(gameMode, blockPos);
                } finally {
                    AbilitiesProxy.INSTANCE.setMayBuild(abilities, false);
                }
            }
        } else {
            breakResult = ServerPlayerGameModeProxy.INSTANCE.destroyBlock(gameMode, blockPos);
        }
        if (!breakResult) {
            this.clearDestroyStageDisplay();
            this.miningProgress = 0;
            return;
        }

        if (customState == null || customState.settings().particles().breakParticle() == null) {
            int stateId = BlockStateUtils.blockStateToId(destroyedState);
            this.sendPacket(ClientboundLevelEventPacketProxy.INSTANCE.newInstance(WorldEvents.BLOCK_BREAK_EFFECT, blockPos, stateId, false));
        }
        this.clearActiveDestroyProgress(true);
        this.destroyPos = null;
        this.miningProgress = 0;
        this.isDestroyingBlock = false;
        this.swingHandAck = false;
        this.destroyedState = null;
        this.serverControlledMining = false;
    }

    public void updateLastSuccessBreakTick() {
        this.lastSuccessfulBreak = this.gameTicks;
    }

    @Override
    public void breakBlock(int x, int y, int z) {
        platformPlayer().breakBlock(new Location(platformPlayer().getWorld(), x, y, z).getBlock());
    }

    private void broadcastDestroyProgress(BlockPos hitPos, float progress) {
        DestroyStageDisplayEntitySetting display = currentDestroyStageDisplay();
        int key = progress < 0 ? -1 : (display != null ? display.itemIndexForProgress(progress) : (int) (progress * 10.0F));
        if (key == this.lastSentState) {
            return;
        }
        this.lastSentState = key;
        if (display != null) {
            this.broadcastDestroyProgressViaDisplay(hitPos, progress, display);
        } else {
            this.broadcastDestroyProgressVanilla(hitPos, key);
        }
    }

    private DestroyStageDisplayEntitySetting currentDestroyStageDisplay() {
        Object state = this.destroyedState;
        if (state == null) return null;
        ImmutableBlockState customState = BlockStateUtils.getOptionalCustomBlockState(state).orElse(null);
        if (customState == null) return null;
        return customState.settings().destroyStageDisplay();
    }

    private void broadcastDestroyProgressVanilla(BlockPos hitPos, int stage) {
        Object packet = ClientboundBlockDestructionPacketProxy.INSTANCE.newInstance(Integer.MAX_VALUE - entityId(), LocationUtils.toBlockPos(hitPos), stage);
        this.sendPacket(packet);
        for (Player other : getTrackedBy()) {
            if (isWithinDestroyRange(hitPos, other)) {
                other.sendPacket(packet);
            }
        }
    }

    private void tickBetterHud() {
        BetterHudCapability capability = this.betterHudCapability;
        if (capability == BetterHudCapability.UNAVAILABLE || this.encoderState != ConnectionState.PLAY || !Config.bedrockBetterHudEnabled()) {
            this.clearBetterHud();
            return;
        }
        int tick = ++this.betterHudTicks;
        if ((tick + this.entityId) % Config.bedrockBetterHudRefreshIntervalTicks() != 0) {
            return;
        }
        BetterHudProvider provider = this.plugin.compatibilityManager().betterHud();
        if (provider == null) {
            this.clearBetterHud();
            return;
        }
        if (this.betterHud == null) {
            this.betterHud = new BetterHudSession();
        }
        ClientboundBetterHudPacket packet = this.betterHud.update(provider, capability, this, tick, this.plugin.logger());
        if (packet == null) {
            return;
        }
        if (capability != this.betterHudCapability || provider != this.plugin.compatibilityManager().betterHud() || !Config.bedrockBetterHudEnabled()) {
            this.betterHud = null;
            packet = ClientboundBetterHudPacket.CLEAR;
        }
        this.sendBetterHud(packet);
    }

    private void clearBetterHud() {
        BetterHudSession session = this.betterHud;
        if (session == null) {
            return;
        }
        this.betterHud = null;
        ClientboundBetterHudPacket clear = session.clear();
        if (clear != null) {
            this.sendBetterHud(clear);
        }
    }

    private void sendBetterHud(ClientboundBetterHudPacket packet) {
        if (this.encoderState != ConnectionState.PLAY || this.plugin.networkManager().getOnlineUser(this.uuid) != this) {
            this.betterHud = null;
            return;
        }
        this.sendCustomPacket(packet);
    }

    public void offerBedrockHandshake() {
        this.hasBedrockExtension = false;
        this.bedrockProtocol = -1;
        this.betterHudCapability = BetterHudCapability.UNAVAILABLE;
        if (!Config.bedrockEnabled()) {
            return;
        }
        this.sendCustomPacket(ClientboundBedrockHandshakePacket.INSTANCE);
    }

    @Override
    public int bedrockProtocol() {
        return this.bedrockProtocol;
    }

    @Override
    public void setBetterHudCapability(BetterHudCapability capability) {
        if (!this.betterHudCapability.equals(capability)) {
            this.betterHudCapability = capability;
        }
    }

    @Override
    public void setBedrockProtocol(int version) {
        if (this.bedrockProtocol == version) {
            return;
        }
        if (version >= 0) {
            this.setGameEdition(GameEdition.BEDROCK);
        }
        this.bedrockProtocol = version;
        this.hasBedrockExtension = version >= 0;
    }

    /**
     * Clears the destruction overlay before the tracked position/state is discarded.
     * Vanilla crack overlays are keyed by breaker id and survive a block replacement;
     * without an explicit reset, a newly placed block at the same position inherits
     * the final crack stage until another update happens.
     */
    private void clearActiveDestroyProgress(boolean clearAllDisplayMiners) {
        BlockPos position = this.destroyPos;
        if (position == null || !this.serverControlledMining) {
            clearDestroyStageDisplay();
            this.lastSentState = -1;
            return;
        }

        if (currentDestroyStageDisplay() != null) {
            if (clearAllDisplayMiners) {
                clearDestroyStageDisplayForAll();
            } else {
                clearDestroyStageDisplay();
            }
        } else {
            broadcastDestroyProgressVanilla(position, -1);
        }
        this.lastSentState = -1;
    }

    public void broadcastDestroyProgressViaDisplay(BlockPos hitPos, float progress, DestroyStageDisplayEntitySetting display) {
        if (progress < 0) {
            clearDestroyStageDisplay();
            return;
        }
        DestroyStageDisplayRecorder.PosKey posKey = new DestroyStageDisplayRecorder.PosKey(platformPlayer().getWorld().getUID(), hitPos.asLong());
        DestroyStageDisplayRecorder.Entry entry = BukkitDestroyStageDisplayRecorder.INSTANCE.getOrCreate(posKey, display, hitPos);
        this.destroyStageEntry = entry;

        entry.minerProgress.put(this.uuid, progress);
        float maxProgress = 0f;
        for (Float p : entry.minerProgress.values()) {
            if (p != null && p > maxProgress) maxProgress = p;
        }
        int newIndex = display.itemIndexForProgress(maxProgress);
        if (newIndex == entry.displayedIndex()) {
            return;
        }
        entry.displayedIndex(newIndex);

        DestroyStageDisplayEntity entity = entry.entity;
        Set<UUID> current = new HashSet<>();
        current.add(this.uuid);
        Set<Player> trackedPlayers = getTrackedBy();
        for (Player other : trackedPlayers) {
            if (isWithinDestroyRange(hitPos, other)) {
                current.add(other.uuid());
            }
        }
        Object removePacket = entity.removePacket();
        entity.removeLeftViewers(current, viewerId -> {
            if (viewerId.equals(this.uuid)) return;
            BukkitServerPlayer serverPlayer = BukkitNetworkManager.instance().getOnlineUser(viewerId);
            if (serverPlayer == null) return;
            serverPlayer.sendPacket(removePacket);
        });
        showDestroyStageDisplayTo(this, entity, newIndex);
        for (Player other : trackedPlayers) {
            if (!isWithinDestroyRange(hitPos, other)) continue;
            showDestroyStageDisplayTo(other, entity, newIndex);
        }
    }

    private void showDestroyStageDisplayTo(Player viewer, DestroyStageDisplayEntity entity, int index) {
        entity.ensureSpawned(viewer, index, viewer::sendPacket);
    }

    public void clearDestroyStageDisplay() {
        DestroyStageDisplayRecorder.Entry entry = this.destroyStageEntry;
        if (entry == null) return;
        DestroyStageDisplayEntity entity = entry.entity;
        this.destroyStageEntry = null;
        this.lastSentState = -1;
        entry.minerProgress.remove(this.uuid);
        if (entry.minerProgress.isEmpty()) {
            BukkitDestroyStageDisplayRecorder.INSTANCE.remove(entry.key);
        } else {
            float maxProgress = 0f;
            for (Float p : entry.minerProgress.values()) {
                if (p != null && p > maxProgress) maxProgress = p;
            }
            int newIndex = entry.display.itemIndexForProgress(maxProgress);
            if (newIndex != entry.displayedIndex()) {
                entry.displayedIndex(newIndex);
                for (UUID viewerId : entity.spawnedViewers()) {
                    BukkitServerPlayer serverPlayer = (BukkitServerPlayer) this.plugin.networkManager().getOnlineUser(viewerId);
                    if (serverPlayer == null) continue;
                    showDestroyStageDisplayTo(serverPlayer, entity, newIndex);
                }
            }
        }
    }

    public void clearDestroyStageDisplayForAll() {
        DestroyStageDisplayRecorder.Entry entry = this.destroyStageEntry;
        if (entry == null) {
            return;
        }
        for (UUID minerId : entry.minerProgress.keys()) {
            BukkitServerPlayer serverPlayer = (BukkitServerPlayer) this.plugin.networkManager().getOnlineUser(minerId);
            if (serverPlayer == null) continue;
            serverPlayer.destroyStageEntry = null;
            serverPlayer.lastSentState = -1;
        }
        BukkitDestroyStageDisplayRecorder.INSTANCE.remove(entry.key);
    }

    private boolean isWithinDestroyRange(BlockPos hitPos, Player other) {
        double d0 = (double) hitPos.x() - other.x();
        double d1 = (double) hitPos.y() - other.y();
        double d2 = (double) hitPos.z() - other.z();
        return d0 * d0 + d1 * d1 + d2 * d2 < 32 * 32;
    }

    @Override
    public double getCachedInteractionRange() {
        if (VersionHelper.isOrAbove1_20_5) {
            if (this.lastUpdateInteractionRangeTick + 20 > this.gameTicks) {
                return this.cachedInteractionRange;
            }
            Object attribute = LivingEntityProxy.INSTANCE.getAttribute(minecraftPlayer(), AttributesProxy.BLOCK_INTERACTION_RANGE);
            if (attribute == null) {
                this.cachedInteractionRange = 4.5d;
            } else {
                this.cachedInteractionRange = AttributeInstanceProxy.INSTANCE.getValue(attribute);
            }
            this.lastUpdateInteractionRangeTick = this.gameTicks;
            return this.cachedInteractionRange;
        } else {
            return 4.5d;
        }
    }

    @Override
    public void onSwingHand() {
        this.swingHandAck = true;
        this.lastSwingHandTick = gameTicks();
    }

    public boolean hasSwingHand() {
        return this.swingHandAck && this.lastSwingHandTick + 2 > gameTicks();
    }

    @Override
    public int entityId() {
        return this.entityId;
    }

    @Override
    public boolean isOnline() {
        org.bukkit.entity.Player player = platformPlayer();
        if (player == null) return false;
        return player.isOnline();
    }

    @Override
    public float yRot() {
        return EntityProxy.INSTANCE.getYRot(this.minecraftPlayer());
    }

    @Override
    public float xRot() {
        return EntityProxy.INSTANCE.getXRot(this.minecraftPlayer());
    }

    @Override
    public boolean isSecondaryUseActive() {
        return isSneaking();
    }

    @Override
    public Direction getDirection() {
        return DirectionUtils.toDirection(platformPlayer().getFacing());
    }

    @Override
    public World world() {
        return BukkitAdaptor.adapt(platformPlayer().getWorld());
    }

    @Override
    public double x() {
        return EntityProxy.INSTANCE.getX(minecraftPlayer());
    }

    @Override
    public double y() {
        return EntityProxy.INSTANCE.getY(minecraftPlayer());
    }

    @Override
    public double z() {
        return EntityProxy.INSTANCE.getZ(minecraftPlayer());
    }

    @Override
    public Object minecraftPlayer() {
        return this.nmsPlayer;
    }

    @Override
    public org.bukkit.entity.Player platformPlayer() {
        return this.bukkitPlayer;
    }

    @Override
    public ChannelHandler connection() {
        if (this.connection == null) {
            Object serverPlayer = minecraftPlayer();
            if (serverPlayer != null) {
                if (VersionHelper.isOrAbove1_20_2) {
                    this.connection = ServerCommonPacketListenerImplProxy.INSTANCE.getConnection(ServerPlayerProxy.INSTANCE.getConnection(serverPlayer));
                } else {
                    this.connection = ServerGamePacketListenerImplProxy.INSTANCE.getConnection(ServerPlayerProxy.INSTANCE.getConnection(serverPlayer));
                }
            } else {
                throw new IllegalStateException("Cannot init or find connection instance for player " + name());
            }
        }
        return this.connection;
    }

    @Override
    public boolean isFakePlayer() {
        return false;
    }

    @Override
    public org.bukkit.entity.Player platformEntity() {
        return platformPlayer();
    }

    @Override
    public Object minecraftEntity() {
        return minecraftPlayer();
    }

    @Override
    public ConcurrentChainedInt2ObjectHashTable<EntityPacketHandler> entityViews() {
        return this.entityTypeView;
    }

    public void setResendSound() {
        resentSoundTick = gameTicks();
    }

    public void setResendSwing() {
        resentSwingTick = gameTicks();
    }

    public boolean shouldResendSound() {
        return resentSoundTick == gameTicks();
    }

    public boolean shouldResendSwing() {
        return resentSwingTick == gameTicks();
    }

    @Override
    public boolean clientCustomBlockEnabled() {
        return this.enableClientCustomBlock;
    }

    @Override
    public void setClientCustomBlock(boolean enable) {
        this.enableClientCustomBlock = enable;
    }

    @Override
    public boolean hasClientMod() {
        return this.clientModProtocol != -1;
    }

    @Override
    public int clientModProtocol() {
        return this.clientModProtocol;
    }

    @Override
    public void setClientModProtocol(int version) {
        this.clientModProtocol = version;
    }

    @Override
    public boolean hasBedrockExtension() {
        return this.hasBedrockExtension;
    }

    @Override
    public void setClientBlockList(IntIdentityList blockList) {
        this.blockList = blockList;
        this.needsBlockStateBitWidthConversion = MiscUtils.ceilLog2(blockList.size()) != MiscUtils.ceilLog2(RegistryUtils.currentBlockRegistrySize());
    }

    @Override
    public boolean needsBlockStateBitWidthConversion() {
        return this.needsBlockStateBitWidthConversion;
    }

    @Override
    public ProtocolVersion protocolVersion() {
        return this.protocolVersion;
    }

    @Override
    public void setProtocolVersion(ProtocolVersion protocolVersion) {
        this.protocolVersion = protocolVersion;
    }

    @Override
    public IntIdentityList clientBlockList() {
        return this.blockList;
    }

    @Override
    public IntIdentityList clientBiomeList() {
        if (this.biomeList == null) {
            this.biomeList = new IntIdentityList(RegistryUtils.currentBiomeRegistrySize());
        }
        return this.biomeList;
    }

    @Override
    public void setClientBiomeList(IntIdentityList biomes) {
        this.biomeList = biomes;
    }

    @Override
    public void addResourcePackUUID(UUID uuid) {
        if (VersionHelper.isOrAbove1_20_3) {
            this.resourcePackUUID.add(uuid);
        }
    }

    @Override
    public boolean isResourcePackLoading(UUID uuid) {
        return this.resourcePackUUID.contains(uuid);
    }

    @Override
    public void setShouldProcessFinishConfiguration(boolean shouldProcess) {
        this.shouldProcessFinishConfiguration = shouldProcess;
    }

    @Override
    public boolean shouldProcessFinishConfiguration() {
        return this.shouldProcessFinishConfiguration;
    }

    public EquipmentLodTracker equipmentLod() {
        return this.equipmentLod;
    }

    @Override
    public void clearEntityView() {
        if (this.equipmentLod != null) this.equipmentLod.clear();
        this.entityTypeView.clear();
        // 玩家自身实体的包处理器不随视野清空（重生/切世界后仍需要血量 metadata 缩放等处理）
        this.entityTypeView.put(this.entityId, SelfPlayerPacketHandler.INSTANCE);
    }

    @Override
    public void unloadCurrentResourcePack() {
        if (!VersionHelper.isOrAbove1_20_3) {
            return;
        }
        if (decoderState() == ConnectionState.PLAY && !this.resourcePackUUID.isEmpty()) {
            for (UUID u : this.resourcePackUUID) {
                sendPacket(ClientboundResourcePackPopPacketProxy.INSTANCE.newInstance(Optional.ofNullable(u)));
            }
            this.resourcePackUUID.clear();
        }
    }

    @Override
    public void performCommand(String command, boolean asOp) {
        org.bukkit.entity.Player player = platformPlayer();
        if (asOp) {
            boolean isOp = player.isOp();
            player.setOp(true);
            try {
                player.performCommand(command);
            } catch (Throwable t) {
                this.plugin.logger().warn("Failed to perform command '" + command + "' for " + this.name() + " as operator", t);
            }
            player.setOp(isOp);
        } else {
            player.performCommand(command);
        }
    }

    @Override
    @SuppressWarnings("UnstableApiUsage")
    public void performCommandAsEvent(String command) {
        String formattedCommand = command.startsWith("/") ? command : "/" + command;
        PlayerCommandPreprocessEvent event = new PlayerCommandPreprocessEvent(platformPlayer(), formattedCommand);
        Bukkit.getPluginManager().callEvent(event);
    }

    @Override
    public void transfer(String server) {
        org.bukkit.entity.Player player = platformPlayer();
        if (player == null) return;
        ByteArrayOutputStream byteArray = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(byteArray);
        try {
            out.writeUTF("Connect");
            out.writeUTF(server);
        } catch (IOException e) {
            this.plugin.logger().warn("Failed to encode transfer data for " + this.name(), e);
            return;
        }
        player.sendPluginMessage(this.plugin.javaPlugin(), "BungeeCord", byteArray.toByteArray());
    }

    @Override
    public void transfer(String host, int port) {
        org.bukkit.entity.Player player = platformPlayer();
        if (player == null) return;
        player.transfer(host, port);
    }

    @Override
    public int foodLevel() {
        return platformPlayer().getFoodLevel();
    }

    @Override
    public void setFoodLevel(int foodLevel) {
        this.platformPlayer().setFoodLevel(Math.clamp(foodLevel, 0, 20));
    }

    @Override
    public float saturation() {
        return platformPlayer().getSaturation();
    }

    @Override
    public void setSaturation(float saturation) {
        this.platformPlayer().setSaturation(saturation);
    }

    @Override
    public CooldownData cooldown() {
        return this.cooldownData;
    }

    @Override
    public boolean isChunkTracked(long chunkPos) {
        return this.trackedChunks.containsKey(chunkPos);
    }

    @Override
    public ClientChunk getTrackedChunk(long chunkPos) {
        return this.trackedChunks.get(chunkPos);
    }

    @Override
    public void addTrackedChunk(long chunkPos, ClientChunk chunkStatus) {
        this.trackedChunks.put(chunkPos, chunkStatus);
    }

    @Override
    public void removeTrackedChunk(long chunkPos) {
        this.trackedChunks.remove(chunkPos);
        if (Config.entityCullingRayTracing()) {
            this.culling.removeLastVisitChunkIfMatches((int) chunkPos, (int) (chunkPos >> 32));
        }
    }

    @Override
    public void clearTrackedChunks() {
        this.trackedChunks.clear();
    }

    @Override
    public Locale locale() {
        if (this.clientLocale != null) {
            return this.clientLocale;
        } else {
            org.bukkit.entity.Player player = this.platformPlayer();
            if (player != null) {
                return player.locale();
            } else {
                return Locale.ENGLISH;
            }
        }
    }

    @Override
    public void setClientLocale(Locale clientLocale) {
        this.clientLocale = clientLocale;
    }

    @Override
    public Locale selectedLocale() {
        if (this.selectedLocale != null) return this.selectedLocale;
        return locale();
    }

    @Override
    public void setSelectedLocale(@Nullable Locale locale) {
        this.selectedLocale = locale;
        if (locale != null) {
            platformPlayer().getPersistentDataContainer().set(SELECTED_LOCALE_KEY, PersistentDataType.STRING, TranslationManager.formatLocale(locale));
        } else {
            platformPlayer().getPersistentDataContainer().remove(SELECTED_LOCALE_KEY);
        }
    }

    @Override
    public void setEntityCullingDistanceScale(double value) {
        value = Math.clamp(value, 0.125, 8);
        this.culling.setDistanceScale(value);
        platformPlayer().getPersistentDataContainer().set(ENTITY_CULLING_DISTANCE_SCALE, PersistentDataType.DOUBLE, value);
    }

    @Override
    public double entityCullingDistanceScale() {
        return this.culling.distanceScale();
    }

    @Override
    public void setDisplayEntityViewDistanceScale(double value) {
        value = Math.clamp(value, 0.125, 8);
        this.displayEntityViewDistance = value;
        platformPlayer().getPersistentDataContainer().set(DISPLAY_ENTITY_VIEW_DISTANCE_SCALE, PersistentDataType.DOUBLE, value);
    }

    @Override
    public double displayEntityViewDistance() {
        return this.displayEntityViewDistance;
    }

    @Override
    public void setEnableEntityCulling(boolean enable) {
        this.enableEntityCulling = enable;
        platformPlayer().getPersistentDataContainer().set(ENABLE_ENTITY_CULLING, PersistentDataType.BOOLEAN, enable);
    }

    @Override
    public boolean enableEntityCulling() {
        return this.enableEntityCulling;
    }

    public boolean itemModelObfuscationEnabled() {
        return this.itemModelObfuscationEnabled;
    }

    public void setItemModelObfuscationEnabled(boolean enabled) {
        if (this.itemModelObfuscationEnabled == enabled) {
            return;
        }
        org.bukkit.entity.Player player = this.platformPlayer();
        PersistentDataContainer data = player.getPersistentDataContainer();
        if (enabled) {
            data.remove(ITEM_MODEL_OBFUSCATION);
        } else {
            data.set(ITEM_MODEL_OBFUSCATION, PersistentDataType.BOOLEAN, false);
        }
        this.itemModelObfuscationEnabled = enabled;
        player.updateInventory();
        if (this.hasClientMod()) {
            this.sendCustomPackets(ClientboundCreativeModeTabItemsPacket.create(this));
        }
    }

    @Override
    public DamageVisibility damageVisibility() {
        return this.damageVisibility;
    }

    @Override
    public void setDamageVisibility(DamageVisibility visibility) {
        this.damageVisibility = visibility;
        platformPlayer().getPersistentDataContainer().set(DAMAGE_VISIBILITY, PersistentDataType.STRING, visibility.name());
    }

    @Override
    public void setEnableFurnitureDebug(boolean enable) {
        this.enableFurnitureDebug = enable;
        if (!enable) {
            this.lastHitFurniture = null;
            this.sendActionBar(Component.empty());
        }
        platformPlayer().getPersistentDataContainer().set(ENABLE_FURNITURE_DEBUG, PersistentDataType.BOOLEAN, enable);
    }

    @Override
    public boolean enableFurnitureDebug() {
        return enableFurnitureDebug;
    }

    @Override
    public void giveExperiencePoints(int xpPoints) {
        platformPlayer().giveExp(xpPoints);
    }

    @Override
    public void giveExperienceLevels(int levels) {
        platformPlayer().giveExpLevels(levels);
    }

    @Override
    public int getXpNeededForNextLevel() {
        return PlayerProxy.INSTANCE.getXpNeededForNextLevel(minecraftPlayer());
    }

    @Override
    public void setExperiencePoints(int experiencePoints) {
        float xpNeededForNextLevel = this.getXpNeededForNextLevel();
        float maxProgressThreshold = (xpNeededForNextLevel - 1.0F) / xpNeededForNextLevel;
        float experienceProgress = MiscUtils.clamp(experiencePoints / xpNeededForNextLevel, 0.0F, maxProgressThreshold);
        platformPlayer().setExp(experienceProgress);
    }

    @Override
    public void setExperienceLevels(int level) {
        platformPlayer().setLevel(level);
    }

    @Override
    public void sendTotemAnimation(Item totem, @Nullable SoundData sound, boolean silent) {
        PlayerUtils.sendTotemAnimation(this, totem, sound, silent);
    }

    @Override
    public void addTrackedBlockEntities(Map<BlockPos, ConstantBlockEntityRenderer> renders) {
        for (Map.Entry<BlockPos, ConstantBlockEntityRenderer> entry : renders.entrySet()) {
            this.trackedBlockEntityRenderers.put(entry.getKey(), new CullableHolder(entry.getValue()));
        }
    }

    @Override
    public void addTrackedBlockEntity(BlockPos blockPos, ConstantBlockEntityRenderer renderer) {
        this.trackedBlockEntityRenderers.put(blockPos, new CullableHolder(renderer));
    }

    @Override
    public CullableHolder getTrackedBlockEntity(BlockPos blockPos) {
        return this.trackedBlockEntityRenderers.get(blockPos);
    }

    @Override
    public void removeTrackedBlockEntities(Collection<BlockPos> renders) {
        for (BlockPos render : renders) {
            CullableHolder remove = this.trackedBlockEntityRenderers.remove(render);
            if (remove != null) {
                remove.remove(this);
            }
        }
    }

    @Override
    public void removeTrackedBlockEntities(BlockPos pos) {
        CullableHolder remove = this.trackedBlockEntityRenderers.remove(pos);
        if (remove != null) {
            remove.remove(this);
        }
    }

    @Override
    public void clearTrackedBlockEntities() {
        this.trackedBlockEntityRenderers.clear();
        this.trackedDynamicBlockEntityRenderers.clear();
    }

    @Override
    public void addTrackedDynamicBlockEntities(Map<BlockPos, DynamicBlockEntityRenderer> renderers) {
        for (Map.Entry<BlockPos, DynamicBlockEntityRenderer> entry : renderers.entrySet()) {
            this.addTrackedDynamicBlockEntity(entry.getKey(), entry.getValue());
        }
    }

    @Override
    public void addTrackedDynamicBlockEntity(BlockPos blockPos, DynamicBlockEntityRenderer renderer) {
        CullableHolder holder = new CullableHolder(renderer, renderer.initialForceVisible(this));
        this.trackedDynamicBlockEntityRenderers.put(blockPos, holder);
        if (holder.forceVisible) {
            holder.setShown(this, true);
        }
    }

    @Override
    public CullableHolder getTrackedDynamicBlockEntity(BlockPos blockPos) {
        return this.trackedDynamicBlockEntityRenderers.get(blockPos);
    }

    @Override
    public void removeTrackedDynamicBlockEntities(Collection<BlockPos> renders) {
        for (BlockPos render : renders) {
            this.removeTrackedDynamicBlockEntity(render);
        }
    }

    @Override
    public void removeTrackedDynamicBlockEntity(BlockPos pos) {
        CullableHolder remove = this.trackedDynamicBlockEntityRenderers.remove(pos);
        if (remove != null) {
            remove.remove(this);
        }
    }

    @Override
    public int clearOrCountMatchingInventoryItems(Predicate<Item> predicate, int count) {
        Predicate<Object> nmsPredicate = nmsStack -> predicate.test(this.plugin.itemManager().wrap(ItemStackUtils.getBukkitStack(nmsStack)));
        Object inventory = PlayerProxy.INSTANCE.getInventory(minecraftPlayer());
        Object inventoryMenu = PlayerProxy.INSTANCE.getInventoryMenu(minecraftPlayer());
        Object craftSlots = InventoryMenuProxy.INSTANCE.getCraftSlots(inventoryMenu);
        return InventoryUtils.clearOrCountMatchingItems(inventory, nmsPredicate, count, craftSlots);
    }

    public void setGameEdition(GameEdition gameEdition) {
        this.gameEdition = gameEdition;
    }

    @Override
    public GameEdition gameEdition() {
        GameEdition gameEdition = this.gameEdition;
        if (gameEdition != null) {
            return gameEdition;
        }
        return this.plugin.compatibilityManager().isBedrockPlayer(this) ? GameEdition.BEDROCK : GameEdition.JAVA;
    }

    @Override
    public CullableHolder getTrackedEntity(int entityId) {
        return this.trackedEntities.get(entityId);
    }

    @Override
    public void addTrackedEntity(int entityId, Cullable cullable) {
        this.trackedEntities.put(entityId, new CullableHolder(cullable));
    }

    @Override
    public void removeTrackedEntity(int entityId) {
        this.trackedEntities.remove(entityId);
    }

    @Override
    public void clearTrackedEntities() {
        this.trackedEntities.clear();
    }

    @Override
    public Cache<Object, Boolean> receivedMapData() {
        return this.receivedMapData;
    }

    @Override
    public FurnitureLightData furnitureLightData() {
        return this.furnitureLightData;
    }

    @Override
    public void playParticle(Key particleId, double x, double y, double z) {
        Object particle = ParticleUtils.getParticleType(particleId);
        if (!ParticleOptionsProxy.CLASS.isInstance(particle)) {
            return;
        }
        boolean overrideLimiter = !VersionHelper.hasPaperPatch && !VersionHelper.isOrAbove1_20_5;
        Object packet = ParticleUtils.createParticlePacket(particle, overrideLimiter, x, y, z, 1, 0, 0, 0, 0);
        if (VersionHelper.hasPaperPatch) {
            Object player = this.minecraftPlayer();
            Object level = EntityProxy.INSTANCE.getLevel(player);
            ServerLevelProxy.INSTANCE.sendParticlesToPlayer(level, player, false, x, y, z, packet);
        } else {
            this.sendPacket(packet);
        }
    }

    private Object rayTrace(Object serverPlayer, double range) {
        Object start = Vec3Proxy.INSTANCE.newInstance(this.eyeLocation.x, this.eyeLocation.y, this.eyeLocation.z);
        Object direction = EntityProxy.INSTANCE.getLookAngle(serverPlayer);
        Object end = Vec3Proxy.INSTANCE.add(
                start,
                Vec3Proxy.INSTANCE.getX(direction) * range,
                Vec3Proxy.INSTANCE.getY(direction) * range,
                Vec3Proxy.INSTANCE.getZ(direction) * range
        );
        Object context = ClipContextProxy.INSTANCE.newInstance(
                start,
                end,
                ClipContextProxy.BlockProxy.OUTLINE,
                ClipContextProxy.FluidProxy.NONE,
                serverPlayer
        );
        return BlockGetterProxy.INSTANCE.clip(EntityProxy.INSTANCE.getLevel(serverPlayer), context);
    }

    public boolean isRangeMining() {
        return this.isRangeMining;
    }

    public void setRangeMining(boolean rangeMining) {
        this.isRangeMining = rangeMining;
    }

    public FurnitureHitData furnitureHitData() {
        return this.furnitureHitData;
    }

    public boolean addObtainedItem(Key item) {
        return this.obtainedItems.add(UniqueKey.create(item));
    }

    public Set<UniqueKey> obtainedItems() {
        return this.obtainedItems;
    }

    @Override
    public void addResourcePackTasks(List<ResourcePackDownloadData> dataList) {
        if (dataList.isEmpty()) return;
        if (VersionHelper.isOrAbove1_20_2) {
            ChannelHandler connection = connection();
            if (connection == null) return;
            Object packetListener = ConnectionProxy.INSTANCE.getPacketListener(connection);
            if (!ServerConfigurationPacketListenerImplProxy.CLASS.isInstance(packetListener)) return;
            Queue<Object> tasks = ServerConfigurationPacketListenerImplProxy.INSTANCE.getConfigurationTasks(packetListener);
            // JoinWorldTask 必须排在资源包之后，否则客户端会先切换到游玩阶段。
            boolean removed = tasks.removeIf(JoinWorldTaskProxy.CLASS::isInstance);
            if (VersionHelper.isOrAbove1_20_3) {
                // 一个批量任务连续发送整批资源包，全部收到允许的终态后才推进配置队列。
                tasks.add(ResourcePackConfigurationTask.create(this, dataList));
            } else {
                // 1.20.2 不支持按 UUID 区分多个资源包，保留原版的单包配置任务。
                ResourcePackDownloadData data = dataList.getFirst();
                tasks.add(ServerResourcePackConfigurationTaskProxy.INSTANCE.newInstance(ResourcePackUtils.createServerResourcePackInfo(data.uuid(), data.url(), data.sha1())));
            }
            if (removed) {
                tasks.add(JoinWorldTaskProxy.INSTANCE.newInstance());
            }
        } else {
            ResourcePackDownloadData data = dataList.getFirst();
            sendPacket(ResourcePackUtils.createPacket(data.uuid(), data.url(), data.sha1()));
        }
    }

    @Override
    public InetAddress address() {
        if (this.address == null) {
            SocketAddress socketAddress = this.channel.remoteAddress();
            if (socketAddress instanceof InetSocketAddress inetSocketAddress) {
                this.address = inetSocketAddress.getAddress();
            }
        }
        return this.address;
    }

    @Override
    public void setItemCooldown(Key id, int ticks) {
        if (VersionHelper.isOrAbove1_21_2) {
            Object serverPlayer = minecraftPlayer();
            Object cooldowns = PlayerProxy.INSTANCE.getCooldowns(serverPlayer);
            ItemCooldownsProxy.INSTANCE.addCooldown(cooldowns, KeyUtils.toIdentifier(id), ticks);
        }
    }

    @Override
    public int getItemCooldown(Key id) {
        if (VersionHelper.isOrAbove1_21_2) {
            Object serverPlayer = minecraftPlayer();
            Object cooldowns = PlayerProxy.INSTANCE.getCooldowns(serverPlayer);
            Map<Object, Object> instanceById = ItemCooldownsProxy.INSTANCE.getCooldowns(cooldowns);
            Object instance = instanceById.get(KeyUtils.toIdentifier(id));
            if (instance != null) {
                return Math.max(0, ItemCooldownsProxy.CooldownInstanceProxy.INSTANCE.getEndTime(instance) - ItemCooldownsProxy.INSTANCE.getTickCount(cooldowns));
            }
        }
        return 0;
    }

    @NotNull
    @Override
    public BukkitItem getItemBySlot(int slot) {
        PlayerInventory inventory = platformPlayer().getInventory();
        return BukkitItemManager.instance().wrap(inventory.getItem(slot));
    }

    @Override
    public PlayerContext constantContext() {
        return this.constantContext;
    }
}
