package net.momirealms.craftengine.bedrock.geyser;

import com.google.gson.JsonObject;
import net.momirealms.craftengine.bedrock.geyser.block.GeyserBlockManager;
import net.momirealms.craftengine.bedrock.geyser.config.GeyserConfig;
import net.momirealms.craftengine.bedrock.geyser.entity.GeyserEntityManager;
import net.momirealms.craftengine.bedrock.geyser.glyph.GeyserGlyphData;
import net.momirealms.craftengine.bedrock.geyser.glyph.GeyserGlyphManager;
import net.momirealms.craftengine.bedrock.geyser.item.GeyserItemManager;
import net.momirealms.craftengine.bedrock.geyser.locale.GeyserTranslationManager;
import net.momirealms.craftengine.bedrock.geyser.locale.GeyserTranslationManagerImpl;
import net.momirealms.craftengine.bedrock.geyser.locale.minecraft.GeyserLanguageManager;
import net.momirealms.craftengine.bedrock.geyser.network.GeyserBedrockPackets;
import net.momirealms.craftengine.bedrock.geyser.network.GeyserBedrockTranslators;
import net.momirealms.craftengine.bedrock.geyser.network.GeyserJavaPackets;
import net.momirealms.craftengine.bedrock.geyser.network.protocol.GeyserCustomPayloads;
import net.momirealms.craftengine.bedrock.geyser.pack.*;
import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayer;
import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayerManager;
import net.momirealms.craftengine.bedrock.geyser.scoreboard.GeyserSidebarManager;
import net.momirealms.craftengine.bedrock.geyser.sound.GeyserSoundMappings;
import org.geysermc.event.PostOrder;
import org.geysermc.event.subscribe.Subscribe;
import org.geysermc.geyser.api.event.bedrock.SessionDisconnectEvent;
import org.geysermc.geyser.api.event.bedrock.SessionInitializeEvent;
import org.geysermc.geyser.api.event.bedrock.SessionLoadResourcePacksEvent;
import org.geysermc.geyser.api.event.lifecycle.*;
import org.geysermc.geyser.api.extension.Extension;
import org.geysermc.geyser.api.pack.PackCodec;
import org.geysermc.geyser.api.pack.PathPackCodec;
import org.geysermc.geyser.api.pack.ResourcePack;
import org.geysermc.geyser.api.pack.option.PriorityOption;
import org.geysermc.geyser.pack.SkullResourcePackManager;
import org.geysermc.geyser.registry.BlockRegistries;
import org.geysermc.geyser.registry.Registries;
import org.geysermc.geyser.registry.type.ItemMappings;
import org.geysermc.geyser.session.GeyserSession;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.Consumer;

@SuppressWarnings("UnstableApiUsage")
public final class CraftEngineGeyserExtension implements Extension {
    private static CraftEngineGeyserExtension instance;

    private GeyserPlayerManager playerManager;
    private GeyserJavaPackets javaPackets;
    private GeyserBedrockTranslators bedrockTranslators;
    private GeyserBedrockPackets bedrockPackets;
    private GeyserSidebarManager sidebarManager;
    private GeyserEntityManager entityManager;
    private GeyserGlyphManager glyphManager;
    private GeyserLanguageManager languageManager;
    private GeyserBlockManager blockManager;
    private GeyserItemManager itemManager;
    private GeyserExtensionData extensionData;
    private volatile GeyserExtensionData.Startup startup;
    private GeyserSoundMappings sounds;
    private GeyserCustomPayloads customPayloads;
    private ResourcePack clientPack;
    private ResourcePack skullPack;
    private boolean sharedPackHasHeadModels;
    private boolean hudUsesViewerHead;
    private Map<ItemMappings, ResourcePack> sharedPacks = Map.of();

    @Subscribe
    public void onPreInitialize(GeyserPreInitializeEvent event) {
        instance = this;
        this.sounds = new GeyserSoundMappings();
        this.playerManager = new GeyserPlayerManager(this);
        GeyserConfig config = new GeyserConfig(this.dataFolder(), this.logger());
        config.load();
        try {
            new GeyserTranslationManagerImpl(this.dataFolder(), this.logger()).load();
        } catch (IOException exception) {
            throw new IllegalStateException("Failed to initialize translations", exception);
        }
        this.blockManager = new GeyserBlockManager();
        this.customPayloads = new GeyserCustomPayloads();
        this.glyphManager = new GeyserGlyphManager();
        this.languageManager = new GeyserLanguageManager();
        this.itemManager = new GeyserItemManager(this);
        try {
            Path dataFile = config.dataFile();
            if (Files.notExists(dataFile)) {
                GeyserTranslationManager.warn("extension.data_missing", dataFile);
                return;
            }
            GeyserExtensionData.Startup data = GeyserExtensionData.read(dataFile, this.dataFolder().resolve("cache"));
            this.entityManager = new GeyserEntityManager(this.playerManager, data.nativeModels());
            this.languageManager.load(data.runtime().languages());
            this.glyphManager.load(data.runtime().glyphs(), data.runtime().chatImages());
            this.extensionData = data.runtime();
            this.startup = data;
            CraftEngineBedrockImages.load(this.extensionData.glyphs());
        } catch (IOException exception) {
            throw new IllegalStateException(GeyserTranslationManager.message("extension.data_failed", exception.getMessage()), exception);
        } catch (RuntimeException | Error failure) {
            this.glyphManager.disable();
            this.languageManager.disable();
            throw failure;
        }
    }

    @Subscribe
    public void onDefineResourcePacks(GeyserDefineResourcePacksEvent event) {
        this.clientPack = null;
        this.skullPack = null;
        if (this.extensionData == null) {
            return;
        }
        Path skullPath = this.geyserApi().configDirectory().resolve("cache/player_skulls.mcpack");
        for (ResourcePack pack : event.resourcePacks()) {
            if (pack.codec() instanceof PathPackCodec codec && skullPath.equals(codec.path())) {
                this.skullPack = pack;
                break;
            }
        }
        try {
            ResourcePack resourcePack = ResourcePack.create(PackCodec.path(this.extensionData.clientPack()));
            event.register(resourcePack);
            this.clientPack = resourcePack;
        } catch (RuntimeException | Error failure) {
            this.abortStartup(failure);
            throw failure;
        }
        // Geyser 重载只重新定义资源包，方块和物品映射仍沿用启动时的注册结果。
        this.duringStartup(data -> {
            Map<String, byte[]> heads = data.items().headModels().textures();
            this.sharedPacks = GeyserSharedPacks.createPacks(data.runtime().sharedPack(), heads, this.itemManager::usesBlockIcon);
            this.sharedPackHasHeadModels = !heads.isEmpty();
            this.hudUsesViewerHead = data.hudUsesViewerHead();
        });
    }

    @Subscribe(postOrder = PostOrder.LAST)
    public void onSessionLoadResourcePacks(SessionLoadResourcePacksEvent event) {
        GeyserPlayer player = this.playerManager.get(event.connection());
        if (player == null) {
            return;
        }
        ResourcePack main = this.clientPack;
        if (main == null || event.resourcePacks().stream().noneMatch(pack -> pack.uuid().equals(main.uuid()))) {
            player.expectPacks(null, null, null, this.skullPack);
            return;
        }
        GeyserSession session = player.session();
        ResourcePack shared = this.sharedPacks.get(Registries.ITEMS.forVersion(session.protocolVersion()));
        if (shared != null) {
            event.register(shared, PriorityOption.NORMAL);
        }
        ResourcePack heads = this.sharedPackHasHeadModels ? shared : null;
        ResourcePack viewer = heads != null || this.hudUsesViewerHead ? this.viewerPack(session) : null;
        if (viewer != null) {
            event.register(viewer, PriorityOption.HIGH);
        }
        player.expectPacks(main, heads, viewer, this.skullPack);
    }

    @Nullable
    private ResourcePack viewerPack(GeyserSession session) {
        try {
            return GeyserHeadTextures.viewer(session.getClientData(), this.extensionData.viewerPack());
        } catch (IOException exception) {
            GeyserTranslationManager.warn("extension.viewer_pack_failed", exception);
            return null;
        }
    }

    @Subscribe
    public void onPostInitialize(GeyserPostInitializeEvent event) {
        this.duringStartup(data -> {
            this.sounds.install(data.soundMappings());
            this.entityManager.initialize(this.glyphManager.glyphs());
            this.sidebarManager = this.extensionData.scoreboard().enabled() && this.glyphManager.glyphs().layout() != null
                    ? new GeyserSidebarManager(this.glyphManager.glyphs().layout(), this.extensionData.scoreboard(), this.extensionData.verticalOffsets())
                    : null;
            this.bedrockPackets = new GeyserBedrockPackets(this.sidebarManager != null);
            this.javaPackets = new GeyserJavaPackets(this.playerManager, Registries.JAVA_PACKET_TRANSLATORS);
            this.bedrockTranslators = new GeyserBedrockTranslators(this.playerManager, Registries.BEDROCK_PACKET_TRANSLATORS);
            this.itemManager.init(this.playerManager);
            this.blockManager.init();
            this.javaPackets.install(this, data.bossBars());
            this.bedrockTranslators.install();
            data.items().headModels().cleanCache();
        });
        this.startup = null;
    }

    private void duringStartup(Consumer<GeyserExtensionData.Startup> action) {
        if (this.startup == null) {
            return;
        }
        try {
            action.accept(this.startup);
        } catch (RuntimeException | Error failure) {
            this.abortStartup(failure);
            throw failure;
        }
    }

    private void abortStartup(Throwable failure) {
        // 重载时只重新定义资源包，失败后保留运行态供下次重载使用。
        if (this.startup == null) {
            return;
        }
        try {
            this.uninstall();
        } catch (RuntimeException | Error cleanup) {
            failure.addSuppressed(cleanup);
        }
    }

    @Subscribe
    public void onDisconnect(SessionDisconnectEvent event) {
        if (this.extensionData != null) {
            this.playerManager.remove(event.connection());
        }
    }

    @Subscribe
    public void onShutdown(GeyserShutdownEvent event) {
        this.uninstall();
    }

    private void uninstall() {
        CraftEngineBedrockImages.load(GeyserGlyphData.EMPTY);
        this.extensionData = null;
        this.startup = null;
        this.clientPack = null;
        this.skullPack = null;
        this.sharedPackHasHeadModels = false;
        this.hudUsesViewerHead = false;
        this.sharedPacks = Map.of();
        if (this.playerManager != null) {
            this.playerManager.disable();
        }
        if (this.javaPackets != null) {
            this.javaPackets.uninstall();
        }
        if (this.bedrockTranslators != null) {
            this.bedrockTranslators.uninstall();
        }
        if (this.blockManager != null) {
            this.blockManager.unload();
        }
        if (this.itemManager != null) {
            this.itemManager.disable();
        }
        if (this.entityManager != null) {
            this.entityManager.disable();
        }
        if (this.sounds != null) {
            this.sounds.uninstall();
        }
        if (this.glyphManager != null) {
            this.glyphManager.disable();
        }
        if (this.languageManager != null) {
            this.languageManager.disable();
        }
    }

    @Subscribe
    public void onDefineCustomSkulls(GeyserDefineCustomSkullsEvent event) {
        this.duringStartup(data -> {
            for (String hash : data.items().skullSkinHashes()) {
                event.register(hash, GeyserDefineCustomSkullsEvent.SkullTextureType.SKIN_HASH);
            }
        });
    }

    // Geyser installs its built-in mushroom mappings after extensions, at NORMAL order.
    // Apply CE's state overrides afterwards so their geometry and mining components survive.
    @Subscribe(postOrder = PostOrder.LAST)
    public void onDefineCustomBlocks(GeyserDefineCustomBlocksEvent event) {
        this.duringStartup(data -> {
            GeyserRegistrationPlan items = data.items();
            GeyserHeadModels heads = items.headModels();
            heads.prepare(items.playerHeads().models(), items.skullSkinHashes(), BlockRegistries.CUSTOM_SKULLS.get(), SkullResourcePackManager.SKULL_SKINS, data.modelHeadCache());
            this.blockManager.registerBlocks(data.blocks(), event, heads);
        });
    }

    @Subscribe
    public void onDefineEntities(GeyserDefineEntitiesEvent event) {
        this.duringStartup(data -> {
            JsonObject displays = data.modelDisplays();
            data.prepareDisplayHeads(displays);
            this.entityManager.registerEntities(displays, event);
        });
    }

    @Subscribe
    public void onDefineEntityProperties(GeyserDefineEntityPropertiesEvent event) {
        this.duringStartup(data -> {
            this.entityManager.registerProperties(event);
            this.itemManager.registerProperties(event);
        });
    }

    @Subscribe
    public void onDefineCustomItems(GeyserDefineCustomItemsEvent event) {
        this.duringStartup(data -> this.itemManager.registerItems(data.items(), data.elytraVariants(), event));
    }

    @Subscribe
    public void onSessionInitialize(SessionInitializeEvent event) {
        if (this.startup != null) {
            ((GeyserSession) event.connection()).disconnect(GeyserTranslationManager.message("extension.starting"));
            return;
        }
        if (this.extensionData != null) {
            this.playerManager.add((GeyserSession) event.connection());
        }
    }

    public static CraftEngineGeyserExtension instance() {
        return instance;
    }

    public GeyserJavaPackets javaPackets() {
        return this.javaPackets;
    }

    public GeyserBedrockPackets bedrockPackets() {
        return this.bedrockPackets;
    }

    public GeyserSidebarManager sidebarManager() {
        return this.sidebarManager;
    }

    public GeyserEntityManager entityManager() {
        return this.entityManager;
    }

    public GeyserGlyphManager glyphManager() {
        return this.glyphManager;
    }

    public GeyserBlockManager blockManager() {
        return this.blockManager;
    }

    public GeyserItemManager itemManager() {
        return this.itemManager;
    }

    public GeyserExtensionData extensionData() {
        return this.extensionData;
    }

    public GeyserCustomPayloads customPayloads() {
        return this.customPayloads;
    }
}
