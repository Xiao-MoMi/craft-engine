package net.momirealms.craftengine.bedrock.geyser.player;

import io.netty.channel.ChannelPipeline;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.momirealms.craftengine.bedrock.geyser.CraftEngineGeyserExtension;
import net.momirealms.craftengine.bedrock.geyser.block.GeyserBlockPlacementHandler;
import net.momirealms.craftengine.bedrock.geyser.config.GeyserConfig;
import net.momirealms.craftengine.bedrock.geyser.entity.GeyserCarrierMounts;
import net.momirealms.craftengine.bedrock.geyser.entity.display.model.GeyserDisplayModelOwners;
import net.momirealms.craftengine.bedrock.geyser.entity.model.GeyserNativeModels;
import net.momirealms.craftengine.bedrock.geyser.glyph.GeyserGlyphData;
import net.momirealms.craftengine.bedrock.geyser.gui.GeyserContainerCloseHandler;
import net.momirealms.craftengine.bedrock.geyser.item.*;
import net.momirealms.craftengine.bedrock.geyser.item.component.GeyserItemComponentPatcher;
import net.momirealms.craftengine.bedrock.geyser.network.GeyserJavaPacketHandler;
import net.momirealms.craftengine.bedrock.geyser.network.GeyserPacketHandler;
import net.momirealms.craftengine.bedrock.geyser.network.protocol.ServerCustomPacket;
import net.momirealms.craftengine.bedrock.geyser.network.protocol.ServerboundBedrockHandshakePacket;
import net.momirealms.craftengine.bedrock.geyser.pack.GeyserExtensionData;
import net.momirealms.craftengine.bedrock.geyser.playerlist.JavaPlayerList;
import net.momirealms.craftengine.bedrock.geyser.scoreboard.SidebarSession;
import net.momirealms.craftengine.bedrock.geyser.title.BetterHudSession;
import net.momirealms.craftengine.bedrock.geyser.title.TitleSession;
import net.momirealms.craftengine.bedrock.network.BedrockProtocol.BetterHudCapability;
import net.momirealms.craftengine.bedrock.network.HardHitboxPayload;
import org.cloudburstmc.math.vector.Vector2f;
import org.cloudburstmc.math.vector.Vector3f;
import org.cloudburstmc.protocol.bedrock.BedrockPeer;
import org.cloudburstmc.protocol.bedrock.data.debugshape.DebugShape;
import org.cloudburstmc.protocol.bedrock.packet.DebugDrawerPacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackClientResponsePacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackStackPacket;
import org.geysermc.floodgate.util.DeviceOs;
import org.geysermc.floodgate.util.UiProfile;
import org.geysermc.geyser.api.pack.ResourcePack;
import org.geysermc.geyser.session.GeyserSession;
import org.geysermc.geyser.session.cache.BlockBreakHandler;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Objects;

public final class GeyserPlayer {
    private final CraftEngineGeyserExtension extension;
    private final GeyserSession session;
    private final Map<String, String> tooltipStyles;
    private final GeyserActiveItemUse activeUse;
    private final GeyserSelfEquipment selfEquipment;
    private final GeyserCarrierMounts carrierMounts = new GeyserCarrierMounts();
    private final GeyserContainerCloseHandler containerClose;
    private final GeyserNativeModels.Connection nativeModels;
    private final GeyserDisplayModelOwners displayOwners;
    private GeyserBlockPlacementHandler placement;
    private GeyserItemComponentPatcher componentPatcher;
    private final GeyserJavaPacketHandler javaConnection;
    private ChannelPipeline packetPipeline;
    private GeyserPacketHandler packetHandler;
    private Int2ObjectMap<HardHitboxPayload> pendingHitboxes;
    private Long2ObjectLinkedOpenHashMap<DebugShape> pendingShapes;
    private Vector3f cameraDirection;
    private Vector3f sampledCameraDirection;
    private Vector2f cameraAngles;
    private JavaPlayerList playerList;
    private SidebarSession sidebar;
    private GeyserItemRuntime items;
    private GeyserItemRuntime tooltipItems;
    private GeyserCreativeInventory creativeInventory;
    private GeyserHeldDye heldDye;
    private GeyserElytraEquipment elytra;
    private BlockBreakHandler originalBlockBreakHandler;
    private BlockBreakHandler blockBreakHandler;
    private String clientPackId;
    private String headPackId;
    private String viewerPackId;
    private String skullPackId;
    private PackStack offeredPacks = PackStack.EMPTY;
    private volatile PackStack loadedPacks = PackStack.EMPTY;
    private final TitleSession titleSession;
    private BetterHudSession betterHud;
    private ServerboundBedrockHandshakePacket handshake;
    private volatile boolean closed;

    GeyserPlayer(CraftEngineGeyserExtension extension, GeyserSession session) {
        this.extension = extension;
        this.nativeModels = extension.entityManager().createNativeConnection(session);
        this.displayOwners = extension.entityManager().createDisplayOwners(session);
        this.session = session;
        this.selfEquipment = new GeyserSelfEquipment(session);
        this.tooltipStyles = extension.extensionData().tooltipStyles();
        this.titleSession = new TitleSession(session.getTickEventLoop(), extension.javaPackets().betterHud() != null);
        this.javaConnection = new GeyserJavaPacketHandler(this, extension.javaPackets());
        this.activeUse = new GeyserActiveItemUse(session, extension.itemManager()::isRegisteredItem);
        this.containerClose = GeyserConfig.containerCloseHandlerEnabled() ? new GeyserContainerCloseHandler(session) : null;
    }

    synchronized void initialize() {
        this.heldDye = this.extension.itemManager().initPlayerDye(this);
        this.componentPatcher = this.extension.itemManager().createComponentPatcher(this);
        this.items = this.extension.itemManager().initPlayer(this);
        this.creativeInventory = this.extension.itemManager().initCreativeInventory(this);
        this.placement = this.extension.blockManager().initPlayer(this, this.extension.itemManager());
        this.elytra = this.extension.itemManager().initPlayerElytra(this);

        ChannelPipeline pipeline = this.session.getUpstream().getSession().getPeer().getChannel().pipeline();
        GeyserPacketHandler handler = new GeyserPacketHandler(this, this.extension.bedrockPackets());
        pipeline.addBefore(BedrockPeer.NAME, "craftengine-packets", handler);
        this.packetPipeline = pipeline;
        this.packetHandler = handler;
        BetterHudSession.Layout layout = this.extension.javaPackets().betterHud();
        if (layout != null) {
            this.betterHud = new BetterHudSession(layout, this.titleSession, handler.deferredWriter(pipeline.context(handler)), this.locale());
        }
    }

    public GeyserJavaPacketHandler javaConnection() {
        return this.javaConnection;
    }

    public GeyserActiveItemUse activeUse() {
        return this.activeUse;
    }

    public GeyserSelfEquipment selfEquipment() {
        return this.selfEquipment;
    }

    public GeyserCarrierMounts carrierMounts() {
        return this.carrierMounts;
    }

    @Nullable
    public GeyserContainerCloseHandler containerClose() {
        return this.containerClose;
    }

    public GeyserSession session() {
        return this.session;
    }

    @Nullable
    public Vector2f displayCameraAngles() {
        Vector3f direction = this.cameraDirection;
        if (!Objects.equals(direction, this.sampledCameraDirection)) {
            this.sampledCameraDirection = direction;
            float lengthSquared = direction == null ? 0 : direction.lengthSquared();
            if (lengthSquared >= 0.8f && lengthSquared <= 1.2f) {
                double horizontal = Math.hypot(direction.getX(), direction.getZ());
                float yaw = horizontal < 1e-5 ? this.session.getPlayerEntity().getYaw() : (float) Math.toDegrees(Math.atan2(-direction.getX(), direction.getZ()));
                float pitch = (float) Math.toDegrees(Math.atan2(-direction.getY(), horizontal));
                this.cameraAngles = Vector2f.from(yaw, pitch);
            } else {
                this.cameraAngles = null;
            }
        }
        return this.cameraAngles;
    }

    public String locale() {
        return this.session.locale();
    }

    public UiProfile uiProfile() {
        return this.session.getClientData().getUiProfile();
    }

    public void expectPacks(@Nullable ResourcePack main, @Nullable ResourcePack heads, @Nullable ResourcePack viewer, @Nullable ResourcePack skulls) {
        this.clientPackId = main == null ? null : main.uuid().toString();
        this.headPackId = heads == null ? null : heads.uuid().toString();
        this.viewerPackId = viewer == null ? null : viewer.uuid().toString();
        this.skullPackId = skulls == null ? null : skulls.uuid().toString();
    }

    public void trackClientPack(ResourcePackStackPacket packet) {
        boolean main = false;
        boolean heads = false;
        boolean viewer = false;
        boolean skulls = false;
        for (ResourcePackStackPacket.Entry entry : packet.getResourcePacks()) {
            String id = entry.getPackId();
            if (id.equals(this.clientPackId)) {
                main = true;
            } else if (id.equals(this.headPackId)) {
                heads = true;
            } else if (id.equals(this.viewerPackId)) {
                viewer = true;
            } else if (id.equals(this.skullPackId)) {
                skulls = true;
            }
        }
        this.offeredPacks = new PackStack(main, main && heads, main && viewer, skulls);
        this.setLoadedPacks(PackStack.EMPTY);
    }

    public void confirmClientPack(ResourcePackClientResponsePacket.Status status) {
        if (this.isClosed()) {
            return;
        }
        if (status == ResourcePackClientResponsePacket.Status.COMPLETED) {
            if (this.offeredPacks.main() && this.playerList == null && this.extension.extensionData().javaPlayerList()) {
                DeviceOs os = this.session.getClientData().getDeviceOs();
                if (os == DeviceOs.UWP || os == DeviceOs.WIN32 || os == DeviceOs.OSX || os == DeviceOs.LINUX) {
                    GeyserExtensionData data = this.extension.extensionData();
                    this.playerList = new JavaPlayerList(this, data.glyphs(), data.playerListRefreshTicks());
                }
            }
            this.setLoadedPacks(this.offeredPacks);
        } else if (status == ResourcePackClientResponsePacket.Status.REFUSED) {
            this.offeredPacks = PackStack.EMPTY;
            this.setLoadedPacks(PackStack.EMPTY);
        }
    }

    private void setLoadedPacks(PackStack packs) {
        boolean loaded = packs.main();
        boolean wasLoaded = this.loadedPacks.main();
        this.loadedPacks = packs;
        if (wasLoaded == loaded) {
            return;
        }
        if (this.items == null) {
            if (loaded) {
                this.tooltipItems = this.extension.itemManager().initTooltipPlayer(this);
            } else if (this.tooltipItems != null) {
                this.tooltipItems.close();
                this.tooltipItems = null;
            }
        }
        if (this.betterHud == null) {
            return;
        }
        if (!loaded) {
            this.betterHud.suspend();
        }
        if (this.handshake != null) {
            this.send(this.handshake.withBetterHud(this.betterHudCapability()));
        }
    }

    public void respondBedrockHandshake() {
        if (this.isClosed()) {
            return;
        }
        this.handshake = this.creativeInventory == null ? ServerboundBedrockHandshakePacket.WITHOUT_CREATIVE_ITEMS : ServerboundBedrockHandshakePacket.WITH_CREATIVE_ITEMS;
        this.send(this.handshake.withBetterHud(this.betterHudCapability()));
    }

    private BetterHudCapability betterHudCapability() {
        BetterHudSession.Layout layout = this.extension.javaPackets().betterHud();
        if (this.betterHud() == null || layout == null) {
            return BetterHudCapability.UNAVAILABLE;
        }
        return BetterHudCapability.of(layout.prefix(), layout.mapping() != null);
    }

    public void resetBetterHud() {
        this.session.ensureInEventLoop(() -> {
            this.handshake = null;
            if (this.betterHud != null) {
                this.betterHud.reset();
            }
        });
    }

    @Nullable
    public TitleSession titleSession() {
        return this.clientPackLoaded() ? this.titleSession : null;
    }

    @Nullable
    public BetterHudSession betterHud() {
        return this.clientPackLoaded() && !this.closed ? this.betterHud : null;
    }

    @Nullable
    public BetterHudSession bossBarFilter() {
        return this.closed ? null : this.betterHud;
    }

    public boolean clientPackLoaded() {
        return this.loadedPacks.main();
    }

    public boolean headModelsLoaded() {
        return this.loadedPacks.headModels();
    }

    public boolean viewerPackLoaded() {
        return this.loadedPacks.viewer();
    }

    public boolean skullPackLoaded() {
        return this.loadedPacks.skulls();
    }

    private record PackStack(boolean main, boolean headModels, boolean viewer, boolean skulls) {
        private static final PackStack EMPTY = new PackStack(false, false, false, false);
    }

    public GeyserGlyphData glyphs() {
        return this.extension.extensionData().glyphs();
    }

    @Nullable
    public GeyserGlyphData itemGlyphs() {
        if (!this.clientPackLoaded() || this.closed) {
            return null;
        }
        GeyserGlyphData data = this.glyphs();
        return data.hasItemGlyphs() ? data : null;
    }

    public Map<String, String> tooltipStyles() {
        return this.clientPackLoaded() && !this.closed ? this.tooltipStyles : Map.of();
    }

    public boolean isClosed() {
        return this.closed || this.session.isClosed();
    }

    @Nullable
    public GeyserItemRuntime items() {
        return this.items;
    }

    @Nullable
    public GeyserCreativeInventory creativeInventory() {
        return this.creativeInventory;
    }

    @Nullable
    public JavaPlayerList playerList() {
        return this.clientPackLoaded() && !this.closed ? this.playerList : null;
    }

    @Nullable
    public synchronized SidebarSession sidebar() {
        if (this.closed || !this.clientPackLoaded() || this.extension.sidebarManager() == null) {
            return null;
        }
        if (this.sidebar == null) {
            this.sidebar = this.extension.sidebarManager().createSession(this.session);
        }
        return this.sidebar;
    }

    public void queueHitbox(HardHitboxPayload hitbox) {
        if (this.pendingHitboxes == null) {
            this.pendingHitboxes = new Int2ObjectOpenHashMap<>();
        }
        this.pendingHitboxes.put(hitbox.entityId(), hitbox);
    }

    @Nullable
    public HardHitboxPayload takeHitbox(int entityId) {
        return this.pendingHitboxes == null ? null : this.pendingHitboxes.remove(entityId);
    }

    public void queueShape(DebugShape shape) {
        if (this.pendingShapes == null) {
            this.pendingShapes = new Long2ObjectLinkedOpenHashMap<>();
        }
        boolean schedule = this.pendingShapes.isEmpty();
        this.pendingShapes.put(shape.getId(), shape);
        if (schedule) {
            this.session.executeInEventLoop(this::flushShapes);
        }
    }

    private void flushShapes() {
        Long2ObjectLinkedOpenHashMap<DebugShape> shapes = this.pendingShapes;
        if (shapes == null || shapes.isEmpty()) {
            return;
        }
        DebugDrawerPacket packet = new DebugDrawerPacket();
        packet.getShapes().addAll(shapes.values());
        shapes.clear();
        this.session.sendUpstreamPacket(packet);
    }

    public void send(ServerCustomPacket packet) {
        this.extension.customPayloads().send(this.session, packet);
    }

    @Nullable
    public GeyserNativeModels.Connection nativeModels() {
        return this.nativeModels;
    }

    @Nullable
    public GeyserDisplayModelOwners displayOwners() {
        return this.displayOwners;
    }

    @Nullable
    public GeyserSelectedItemHandler selectedItems() {
        return this.items == null ? null : this.items.selectedHandler();
    }

    @Nullable
    public GeyserSelectedItemHandler inventoryItems() {
        return this.tooltipItems == null ? this.selectedItems() : this.tooltipItems.selectedHandler();
    }

    @Nullable
    public GeyserHeldDye heldDye() {
        return this.heldDye;
    }

    @Nullable
    public GeyserElytraEquipment elytra() {
        return this.elytra;
    }

    @Nullable
    public GeyserBlockPlacementHandler placement() {
        return this.placement;
    }

    @Nullable
    public GeyserItemComponentPatcher componentPatcher() {
        return this.componentPatcher;
    }

    public void cameraDirection(Vector3f direction) {
        this.cameraDirection = direction;
    }

    public void blockBreakHandler(BlockBreakHandler handler) {
        this.originalBlockBreakHandler = this.session.getBlockBreakHandler();
        this.blockBreakHandler = handler;
        this.session.setBlockBreakHandler(handler);
    }

    void close() {
        SidebarSession connection;
        synchronized (this) {
            if (this.closed) {
                return;
            }
            this.closed = true;
            connection = this.sidebar;
            this.sidebar = null;
        }
        this.javaConnection.close();
        if (connection != null) {
            connection.close();
        }
        this.session.executeInEventLoop(() -> {
            if (!this.session.isClosed()) {
                try {
                    this.setLoadedPacks(PackStack.EMPTY);
                } catch (RuntimeException | LinkageError e) {
                    this.extension.logger().error("Failed to clear BetterHud on disconnect", e);
                }
            }
            this.handshake = null;
            this.titleSession.close();
            this.betterHud = null;
            if (this.playerList != null) {
                this.playerList.close();
                this.playerList = null;
            }
            if (this.elytra != null) {
                this.elytra.close();
            }
            if (this.blockBreakHandler != null && this.session.getBlockBreakHandler() == this.blockBreakHandler) {
                this.session.setBlockBreakHandler(this.originalBlockBreakHandler);
            }
            if (this.creativeInventory != null) {
                this.creativeInventory.close();
            }
            if (this.items != null) {
                this.items.close();
            }
            if (this.tooltipItems != null) {
                this.tooltipItems.close();
            }
            ChannelPipeline pipeline = this.packetPipeline;
            GeyserPacketHandler handler = this.packetHandler;
            this.packetPipeline = null;
            this.packetHandler = null;
            if (pipeline != null && pipeline.channel().isOpen()) {
                pipeline.channel().eventLoop().execute(() -> {
                    if (pipeline.context(handler) != null) {
                        pipeline.remove(handler);
                    }
                });
            }
            this.pendingHitboxes = null;
            this.pendingShapes = null;
        });
    }
}
