package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import kr.toxicity.hud.api.BetterHud;
import kr.toxicity.hud.api.BetterHudAPI;
import kr.toxicity.hud.api.plugin.ReloadState;
import net.momirealms.craftengine.bukkit.compatibility.betterhud.BetterHudReload.Result;
import net.momirealms.craftengine.bukkit.compatibility.betterhud.BetterHudReload.Settings;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.core.pack.bedrock.hud.BetterHudCompiler;
import net.momirealms.craftengine.core.pack.bedrock.hud.BetterHudPack;
import net.momirealms.craftengine.core.plugin.compatibility.BetterHudProvider;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.logger.PluginLogger;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;

public final class BetterHudBridge {
    private final BetterHud api = BetterHudAPI.inst();
    private final PluginLogger logger;
    private final BetterHudReload reload;
    private final BetterHudPointers pointers;

    public BetterHudBridge(BukkitCraftEngine plugin) {
        Executor executor = plugin.scheduler().async();
        this.logger = plugin.logger();
        this.reload = new BetterHudReload(executor, this.logger);
        this.pointers = new BetterHudPointers(executor, this.logger);
        this.reloadConfig();
        this.api.addReloadStartTask(this.reload::begin);
        this.api.addReloadEndTask(this::onReloaded);
    }

    public void reloadConfig() {
        Settings settings = Config.bedrockBetterHudEnabled()
                ? new Settings(Config.bedrockBetterHudRendered(), Config.bedrockBetterHudRefreshIntervalTicks(), Config.bedrockBetterHudStaticGuiScale())
                : null;
        this.reload.configure(settings);
    }

    private void onReloaded(ReloadState state) {
        if (state instanceof ReloadState.Success success) {
            this.reload.submit(settings -> this.compile(settings, success.resourcePack()));
        } else if (state instanceof ReloadState.Failure failure) {
            this.reload.fail(failure.throwable());
        }
    }

    private Result compile(Settings settings, Map<String, byte[]> resources) {
        BetterHudConfig.checkSettings(this.logger);
        String namespace = this.api.getEncodedNamespace();
        BetterHudConfig config = BetterHudConfig.read(this.api.bootstrap().dataFolder(), settings.rendered());
        Set<Key> fonts = BetterHudCompiler.fontIds(namespace, resources.keySet().stream());
        BetterHudProvider provider = settings.rendered()
                ? this.compileRendered(namespace, resources, config, settings.staticGuiScale())
                : new BetterHudDirectCompiler(config, this.logger, settings.refreshTicks(), settings.staticGuiScale()).compile(namespace, this.pointers);
        return new Result(provider, fonts);
    }

    private BetterHudProvider compileRendered(String namespace, Map<String, byte[]> resources, BetterHudConfig config, int staticGuiScale) {
        BetterHudPack pack = BetterHudCompiler.compile(
                namespace,
                resources,
                this.logger,
                BetterHudTints.collect(config, this.logger),
                BetterHudHeads.collect(config, this.logger),
                BetterHudHeads.imageFiles(),
                staticGuiScale
        );
        return () -> pack;
    }

    @Nullable
    public BetterHudProvider provider() {
        return this.reload.provider();
    }

    public BetterHudPack.Assets assets() {
        return this.reload.assets();
    }
}
