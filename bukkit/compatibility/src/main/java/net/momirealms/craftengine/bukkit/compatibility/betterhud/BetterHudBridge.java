package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import kr.toxicity.hud.api.BetterHudAPI;
import kr.toxicity.hud.api.bukkit.event.PluginReloadedEvent;
import kr.toxicity.hud.api.plugin.ReloadState;
import net.momirealms.craftengine.bukkit.api.event.AsyncResourcePackCacheEvent;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.core.pack.bedrock.hud.BetterHudCompiler;
import net.momirealms.craftengine.core.pack.bedrock.hud.BetterHudPack;
import net.momirealms.craftengine.core.plugin.compatibility.BetterHudProvider;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.logger.PluginLogger;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

public final class BetterHudBridge implements Listener {
    private static final long LOAD_TIMEOUT_MILLIS = 30_000;
    private final BukkitCraftEngine plugin;
    private final Plugin betterHud;
    private final Consumer<BetterHudBridge> detach;
    private final BetterHudSnapshots snapshots;
    private final BetterHudPointers pointers;
    private Map<String, List<String>> loadedLayouts;
    private boolean closed;

    public BetterHudBridge(BukkitCraftEngine plugin, Plugin betterHud, Consumer<BetterHudBridge> detach) {
        this.plugin = plugin;
        this.betterHud = betterHud;
        this.detach = detach;
        this.snapshots = new BetterHudSnapshots(plugin.scheduler().async(), this::load, LOAD_TIMEOUT_MILLIS);
        this.pointers = new BetterHudPointers(plugin.scheduler().async(), plugin.logger());
        Bukkit.getPluginManager().registerEvents(this, plugin.javaPlugin());
    }

    private boolean enabled() {
        return !this.closed && this.plugin.javaPlugin().isEnabled() && this.betterHud.isEnabled() && Config.bedrockBetterHudEnabled();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public synchronized void onCache(AsyncResourcePackCacheEvent event) {
        // BetterHud 在本事件中同步合并资源，结束通知却在另一线程派发。先登记本轮等待，防止打包读到旧快照。
        if (this.enabled() && BetterHudConfig.mergesResources()) {
            this.snapshots.beginReload();
        }
    }

    @EventHandler
    public synchronized void onReloaded(PluginReloadedEvent event) {
        if (!this.enabled()) {
            this.snapshots.clear();
            return;
        }
        if (event.getState() instanceof ReloadState.Failure failure) {
            this.snapshots.fail(failure.throwable());
            return;
        }
        if (!(event.getState() instanceof ReloadState.Success success)) {
            return;
        }
        String namespace = BetterHudAPI.inst().getEncodedNamespace();
        Map<String, byte[]> resources = success.resourcePack();
        Set<Key> fonts = BetterHudCompiler.fontIds(namespace, resources.keySet().stream());
        this.loadedLayouts = null;
        BetterHudSnapshots.Loader rendered = Config.bedrockBetterHudRendered() ? cancelled -> this.compile(namespace, resources, cancelled) : null;
        this.snapshots.finishReload(fonts, rendered);
    }

    @EventHandler
    public void onDisable(PluginDisableEvent event) {
        if (event.getPlugin() == this.betterHud || event.getPlugin() == this.plugin.javaPlugin()) {
            this.close();
        }
    }

    public synchronized void close() {
        if (!this.closed) {
            this.closed = true;
            this.loadedLayouts = null;
            this.snapshots.clear();
            HandlerList.unregisterAll(this);
            this.detach.accept(this);
        }
    }

    public synchronized void reload() {
        if (!this.enabled()) {
            this.close();
            return;
        }
        try {
            boolean loading = BetterHudAPI.inst().isOnReload() || (this.plugin.isEnabling() && BetterHudConfig.mergesResources());
            this.snapshots.refresh(Config.bedrockBetterHudRendered(), loading);
        } catch (RuntimeException | LinkageError failure) {
            this.close();
            this.plugin.logger().warn("Failed to initialize BetterHud for Bedrock", failure);
        }
    }

    private BetterHudConfig readConfig(boolean rendered, BooleanSupplier cancelled) {
        BetterHudConfig config = BetterHudConfig.read(this.betterHud.getDataFolder(), rendered, cancelled);
        // 仅重载 CE 时，磁盘上的 HUD 可能已指向另一个布局。按 BetterHud 加载轮次核对引用，避免把 follow 误画为本人。
        synchronized (this) {
            if (!cancelled.getAsBoolean()) {
                if (this.loadedLayouts == null) {
                    this.loadedLayouts = config.huds.layoutNames();
                } else {
                    config.huds.verifyAgainst(this.loadedLayouts);
                }
            }
        }
        return config;
    }

    @Nullable
    private BetterHudProvider compile(String namespace, Map<String, byte[]> resources, BooleanSupplier cancelled) {
        try {
            PluginLogger logger = this.plugin.logger();
            BetterHudConfig.checkSettings(logger);
            BetterHudConfig config = this.readConfig(true, cancelled);
            Set<Integer> colors = BetterHudTints.collect(config, logger, cancelled);
            Map<String, Set<Integer>> selfHeads = BetterHudHeads.collect(config, logger, cancelled);
            BetterHudPack pack = BetterHudCompiler.compile(
                    namespace,
                    resources,
                    logger,
                    colors,
                    selfHeads,
                    BetterHudHeads.imageFiles(),
                    Config.bedrockBetterHudStaticGuiScale(),
                    cancelled
            );
            if (pack == null && !cancelled.getAsBoolean()) {
                throw new IllegalStateException("Invalid BetterHud mapping");
            }
            return pack == null ? null : () -> pack;
        } catch (RuntimeException | LinkageError e) {
            this.plugin.logger().warn("Failed to compile BetterHud output for Bedrock", e);
            throw e;
        }
    }

    @Nullable
    private BetterHudProvider load(BooleanSupplier cancelled) {
        try {
            if (Config.bedrockBetterHudRendered()) {
                return null;
            }
            PluginLogger logger = this.plugin.logger();
            BetterHudAdapter adapter = new BetterHudAdapter(Config.bedrockBetterHudRefreshIntervalTicks(), this.pointers, Config.bedrockBetterHudStaticGuiScale());
            BetterHudConfig.checkSettings(logger);
            BetterHudPack pack = adapter.load(this.readConfig(false, cancelled), logger, cancelled);
            if (pack == null) {
                return null;
            }
            if (pack.slots().isEmpty()) {
                logger.warn("BetterHud has no supported HUD layouts for Bedrock");
                return () -> pack;
            }
            return new Snapshot(pack, adapter, logger);
        } catch (RuntimeException | LinkageError e) {
            this.plugin.logger().warn("Failed to load BetterHud layouts for Bedrock", e);
            throw e;
        }
    }

    @Nullable
    public BetterHudProvider provider() {
        return this.snapshots.provider();
    }

    public BetterHudPack.Assets assets() {
        BetterHudPack.Assets assets = this.snapshots.assets();
        if (assets.pack() == null && Config.bedrockBetterHudRendered()) {
            this.plugin.logger().warn("No current BetterHud mapping. Reload BetterHud before generating .cedata, or use renderer: direct");
        }
        if (assets.fonts().isEmpty()) {
            Set<Key> fonts = BetterHudConfig.existingFonts(this.betterHud.getDataFolder(), this.plugin.logger());
            return new BetterHudPack.Assets(assets.pack(), fonts);
        }
        return assets;
    }

    private record Snapshot(BetterHudPack pack, BetterHudAdapter adapter, PluginLogger logger) implements BetterHudProvider {
        @Override
        public Renderer newRenderer() {
            return this.adapter.newRenderer(this.logger);
        }
    }
}
